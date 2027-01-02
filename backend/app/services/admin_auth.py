from __future__ import annotations

import base64
import binascii
import hashlib
import hmac
import math
import re
import secrets
import struct
import uuid
from datetime import datetime, timedelta, timezone
from typing import Any, Optional
from urllib.parse import quote

from cryptography.exceptions import InvalidSignature
from cryptography.hazmat.primitives import hashes, serialization
from cryptography.hazmat.primitives.asymmetric import ec
from fastapi import HTTPException, status
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.permissions import is_elevated_role
from app.core.security import (
    AuthContext,
    create_admin_access_token,
    create_admin_refresh_token,
    decode_token,
    decrypt_sensitive,
    encrypt_sensitive,
)
from app.models.entities import (
    AdminDevice,
    AdminMfaCredential,
    AdminRecoveryCode,
    AuthSession,
    AuthThrottle,
    StepUpChallenge,
    User,
)
from app.services.audit import record_audit

STEP_UP_CANONICAL_PREFIX = "guardian-admin-stepup-v1"
DEVICE_ENROLLMENT_PREFIX = "guardian-admin-device-enroll-v1"
_ACTION_RE = re.compile(r"^[a-z0-9][a-z0-9_.:-]{2,79}$")
_SHA256_RE = re.compile(r"^[0-9a-f]{64}$")
_RECOVERY_ALPHABET = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _as_utc(value: Optional[datetime]) -> Optional[datetime]:
    if value is None:
        return None
    return value if value.tzinfo is not None else value.replace(tzinfo=timezone.utc)


def _iso(value: Optional[datetime]) -> Optional[str]:
    aware = _as_utc(value)
    return aware.isoformat() if aware else None


def _sha256_hex(value: str) -> str:
    return hashlib.sha256(value.encode("utf-8")).hexdigest()


def _decode_b64(value: str) -> bytes:
    text = (value or "").strip()
    if not text:
        raise ValueError("empty signature")
    padded = text + "=" * (-len(text) % 4)
    try:
        return base64.b64decode(padded, altchars=b"-_", validate=True)
    except (binascii.Error, ValueError) as exc:
        try:
            return base64.b64decode(padded, validate=True)
        except (binascii.Error, ValueError):
            raise ValueError("invalid base64") from exc


def _throttle_key(scope: str, identifier: str) -> str:
    return f"{scope}:{identifier}"[:160]


def check_auth_throttle(db: Session, scope: str, identifier: str) -> None:
    row = db.get(AuthThrottle, _throttle_key(scope, identifier))
    if row is None or row.locked_until is None:
        return
    now = utcnow()
    locked_until = _as_utc(row.locked_until)
    if locked_until is not None and locked_until > now:
        retry_after = max(1, int(math.ceil((locked_until - now).total_seconds())))
        raise HTTPException(
            status_code=status.HTTP_429_TOO_MANY_REQUESTS,
            detail="Too many failed security attempts. Try again later.",
            headers={"Retry-After": str(retry_after)},
        )
    row.failures = 0
    row.locked_until = None
    row.window_started_at = now
    row.updated_at = now
    db.flush()


def register_auth_failure(db: Session, scope: str, identifier: str) -> None:
    settings = get_settings()
    key = _throttle_key(scope, identifier)
    row = db.get(AuthThrottle, key)
    now = utcnow()
    window = timedelta(minutes=max(1, int(settings.admin_auth_failure_window_minutes)))
    if row is None:
        row = AuthThrottle(
            key=key,
            failures=0,
            window_started_at=now,
            updated_at=now,
        )
        db.add(row)
    else:
        started = _as_utc(row.window_started_at)
        if started is None or started + window <= now:
            row.failures = 0
            row.window_started_at = now
            row.locked_until = None
    row.failures = int(row.failures or 0) + 1
    if row.failures >= max(1, int(settings.admin_login_max_failures)):
        row.locked_until = now + timedelta(
            minutes=max(1, int(settings.admin_login_lockout_minutes))
        )
    row.updated_at = now
    db.commit()


def clear_auth_throttle(db: Session, scope: str, identifier: str) -> None:
    row = db.get(AuthThrottle, _throttle_key(scope, identifier))
    if row is not None:
        db.delete(row)
        db.flush()


# ---------------------------------------------------------------------------
# TOTP and recovery codes
# ---------------------------------------------------------------------------


def generate_totp_secret() -> str:
    return base64.b32encode(secrets.token_bytes(20)).decode("ascii").rstrip("=")


def _decode_totp_secret(secret: str) -> bytes:
    text = re.sub(r"\s+", "", (secret or "").upper())
    padded = text + "=" * (-len(text) % 8)
    return base64.b32decode(padded, casefold=True)


def totp_step(at: Optional[datetime] = None) -> int:
    timestamp = (_as_utc(at) or utcnow()).timestamp()
    return int(timestamp // 30)


def _totp_code_for_step(secret: str, step: int) -> str:
    digest = hmac.new(
        _decode_totp_secret(secret),
        struct.pack(">Q", step),
        hashlib.sha1,
    ).digest()
    offset = digest[-1] & 0x0F
    value = struct.unpack(">I", digest[offset : offset + 4])[0] & 0x7FFFFFFF
    return f"{value % 1_000_000:06d}"


def generate_totp_code(secret: str, at: Optional[datetime] = None) -> str:
    """Helper for tests and admin tooling; never exposes a code to clients."""
    return _totp_code_for_step(secret, totp_step(at))


def verify_totp_code(
    secret: str,
    code: str,
    *,
    last_used_step: Optional[str] = None,
    at: Optional[datetime] = None,
) -> Optional[int]:
    candidate = re.sub(r"\s+", "", (code or ""))
    if not re.fullmatch(r"\d{6}", candidate):
        return None
    current = totp_step(at)
    last = -1
    if last_used_step not in (None, ""):
        try:
            last = int(last_used_step)
        except (TypeError, ValueError):
            last = -1
    try:
        for step in (current - 1, current, current + 1):
            if step <= last:
                continue
            if hmac.compare_digest(candidate, _totp_code_for_step(secret, step)):
                return step
    except (binascii.Error, ValueError):
        return None
    return None


def build_totp_uri(email: str, secret: str) -> str:
    issuer = "Guardian Admin"
    label = quote(f"{issuer}:{email}")
    return (
        f"otpauth://totp/{label}?secret={secret}&issuer={quote(issuer)}"
        "&algorithm=SHA1&digits=6&period=30"
    )


def get_mfa_credential(db: Session, user_id: str) -> Optional[AdminMfaCredential]:
    return (
        db.query(AdminMfaCredential)
        .filter(AdminMfaCredential.user_id == user_id)
        .first()
    )


def start_totp_enrollment(db: Session, user: User) -> tuple[str, str]:
    existing = get_mfa_credential(db, user.id)
    if existing is not None and existing.is_confirmed:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="TOTP is already configured. Use the recovery process to reset it.",
        )
    secret = generate_totp_secret()
    encrypted = encrypt_sensitive(secret)
    if encrypted is None:
        raise HTTPException(status_code=500, detail="Unable to secure TOTP secret")
    if existing is None:
        existing = AdminMfaCredential(user_id=user.id, totp_secret_encrypted=encrypted)
        db.add(existing)
    else:
        existing.totp_secret_encrypted = encrypted
    existing.is_confirmed = False
    existing.confirmed_at = None
    existing.last_used_step = None
    db.flush()
    return secret, build_totp_uri(user.email, secret)


def confirm_totp_enrollment(
    db: Session, user: User, credential: AdminMfaCredential, code: str
) -> bool:
    secret = decrypt_sensitive(credential.totp_secret_encrypted)
    if secret is None:
        return False
    step = verify_totp_code(secret, code)
    if step is None:
        return False
    now = utcnow()
    credential.is_confirmed = True
    credential.confirmed_at = now
    credential.last_used_step = str(step)
    credential.updated_at = now
    db.flush()
    return True


def consume_totp_login(
    credential: AdminMfaCredential, code: str
) -> bool:
    if not credential.is_confirmed:
        return False
    secret = decrypt_sensitive(credential.totp_secret_encrypted)
    if secret is None:
        return False
    step = verify_totp_code(
        secret, code, last_used_step=credential.last_used_step
    )
    if step is None:
        return False
    credential.last_used_step = str(step)
    return True


def _recovery_hash(code: str) -> str:
    normalized = re.sub(r"[^A-Z0-9]", "", (code or "").upper())
    key = hashlib.sha256(
        (get_settings().jwt_secret + ":guardian-admin-recovery").encode("utf-8")
    ).digest()
    return hmac.new(key, normalized.encode("ascii", errors="ignore"), hashlib.sha256).hexdigest()


def generate_recovery_codes(count: int = 10) -> list[str]:
    codes: list[str] = []
    for _ in range(count):
        groups = [
            "".join(secrets.choice(_RECOVERY_ALPHABET) for _ in range(4))
            for _ in range(3)
        ]
        codes.append("-".join(groups))
    return codes


def replace_recovery_codes(db: Session, user_id: str) -> list[str]:
    db.query(AdminRecoveryCode).filter(AdminRecoveryCode.user_id == user_id).delete(
        synchronize_session=False
    )
    plain = generate_recovery_codes()
    for code in plain:
        db.add(AdminRecoveryCode(user_id=user_id, code_hash=_recovery_hash(code)))
    db.flush()
    return plain


def consume_recovery_code(db: Session, user_id: str, code: str) -> bool:
    if not (code or "").strip():
        return False
    row = (
        db.query(AdminRecoveryCode)
        .filter(
            AdminRecoveryCode.user_id == user_id,
            AdminRecoveryCode.code_hash == _recovery_hash(code),
            AdminRecoveryCode.used_at.is_(None),
        )
        .first()
    )
    if row is None:
        return False
    row.used_at = utcnow()
    db.flush()
    return True


def user_from_mfa_token(db: Session, token: str) -> User:
    payload = decode_token(token, expected_type="admin_mfa")
    user = db.get(User, payload.get("sub"))
    if (
        user is None
        or not user.is_active
        or user.deleted_at is not None
        or not is_elevated_role(user.role)
    ):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Admin login challenge is no longer valid",
        )
    if int(payload.get("ep", -1)) != int(user.auth_epoch or 0):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Admin login challenge is no longer valid",
        )
    return user


# ---------------------------------------------------------------------------
# Revocable admin sessions
# ---------------------------------------------------------------------------


def _active_device_for_user(
    db: Session, user_id: str, device_id: Optional[str]
) -> Optional[AdminDevice]:
    if not device_id:
        return None
    return (
        db.query(AdminDevice)
        .filter(
            AdminDevice.user_id == user_id,
            AdminDevice.device_id == device_id,
            AdminDevice.status == "active",
            AdminDevice.public_key_pem.isnot(None),
        )
        .first()
    )


def _issue_session_tokens(
    user: User, session: AuthSession, *, now: Optional[datetime] = None
) -> tuple[str, str, int]:
    current = now or utcnow()
    jti = secrets.token_hex(24)
    access, expires_in = create_admin_access_token(
        user.id,
        user.role,
        int(user.auth_epoch or 0),
        session_id=session.id,
        device_id=session.admin_device_id,
    )
    refresh = create_admin_refresh_token(
        user.id,
        user.role,
        int(user.auth_epoch or 0),
        session_id=session.id,
        device_id=session.admin_device_id,
        jti=jti,
        expires_at=_as_utc(session.absolute_expires_at) or current,
    )
    session.refresh_jti = jti
    session.refresh_token_hash = _sha256_hex(refresh)
    session.last_used_at = current
    return access, refresh, expires_in


def create_admin_session(
    db: Session,
    user: User,
    *,
    device_id: Optional[str] = None,
    ip: Optional[str] = None,
    user_agent: Optional[str] = None,
) -> tuple[AuthSession, str, str, int]:
    settings = get_settings()
    now = utcnow()
    device = _active_device_for_user(db, user.id, device_id)
    session = AuthSession(
        id=str(uuid.uuid4()),
        user_id=user.id,
        admin_device_id=device.id if device is not None else None,
        refresh_jti="pending",
        refresh_token_hash="pending",
        ip=(ip or "")[:64] or None,
        user_agent=(user_agent or "")[:255] or None,
        created_at=now,
        last_used_at=now,
        idle_expires_at=now + timedelta(minutes=max(1, int(settings.admin_session_idle_minutes))),
        absolute_expires_at=now
        + timedelta(hours=max(1, int(settings.admin_session_absolute_hours))),
    )
    db.add(session)
    db.flush()
    access, refresh, expires_in = _issue_session_tokens(user, session, now=now)
    if device is not None:
        device.last_used_at = now
    db.flush()
    return session, access, refresh, expires_in


def rotate_admin_session(
    db: Session, refresh_token: str
) -> tuple[AuthSession, User, str, str, int]:
    settings = get_settings()
    payload = decode_token(refresh_token, expected_type="admin_refresh")
    session_id = payload.get("sid")
    if not session_id:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid admin refresh token",
        )
    session = db.get(AuthSession, session_id)
    if session is None:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Admin session not found",
        )
    now = utcnow()
    if session.revoked_at is not None:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Admin session revoked",
        )
    token_hash = _sha256_hex(refresh_token)
    stored_hash = session.refresh_token_hash or ""
    if payload.get("jti") != session.refresh_jti or not hmac.compare_digest(
        token_hash, stored_hash
    ):
        session.revoked_at = now
        session.revoked_reason = "refresh_reuse_detected"
        record_audit(
            db,
            actor_user_id=session.user_id,
            actor_role="anonymous",
            action="auth.admin_refresh_reuse_detected",
            resource_type="auth_session",
            resource_id=session.id,
        )
        db.commit()
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Refresh token reuse detected; admin session revoked",
        )

    idle_expiry = _as_utc(session.idle_expires_at)
    absolute_expiry = _as_utc(session.absolute_expires_at)
    if (idle_expiry is not None and idle_expiry <= now) or (
        absolute_expiry is not None and absolute_expiry <= now
    ):
        session.revoked_at = now
        session.revoked_reason = "expired"
        db.commit()
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Admin session expired. Please sign in again.",
        )

    user = db.get(User, session.user_id)
    if (
        user is None
        or not user.is_active
        or user.deleted_at is not None
        or not is_elevated_role(user.role)
        or int(payload.get("ep", -1)) != int(user.auth_epoch or 0)
    ):
        session.revoked_at = now
        session.revoked_reason = "account_invalid"
        db.commit()
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Admin account is no longer eligible for this session",
        )

    session.idle_expires_at = now + timedelta(
        minutes=max(1, int(settings.admin_session_idle_minutes))
    )
    access, refresh, expires_in = _issue_session_tokens(user, session, now=now)
    if session.admin_device_id:
        device = db.get(AdminDevice, session.admin_device_id)
        if device is not None:
            device.last_used_at = now
    db.flush()
    return session, user, access, refresh, expires_in


def revoke_session(session: AuthSession, reason: str) -> bool:
    if session.revoked_at is not None:
        return False
    session.revoked_at = utcnow()
    session.revoked_reason = (reason or "revoked")[:64]
    return True


def revoke_user_admin_sessions(
    db: Session,
    user_id: str,
    *,
    reason: str,
    except_session_id: Optional[str] = None,
) -> int:
    query = db.query(AuthSession).filter(
        AuthSession.user_id == user_id,
        AuthSession.revoked_at.is_(None),
    )
    if except_session_id:
        query = query.filter(AuthSession.id != except_session_id)
    rows = query.all()
    now = utcnow()
    for row in rows:
        row.revoked_at = now
        row.revoked_reason = (reason or "revoked")[:64]
    return len(rows)


def serialize_session(session: AuthSession, current_session_id: Optional[str] = None) -> dict[str, Any]:
    return {
        "id": session.id,
        "admin_device_id": session.admin_device_id,
        "ip": session.ip,
        "user_agent": session.user_agent,
        "created_at": _iso(session.created_at),
        "last_used_at": _iso(session.last_used_at),
        "idle_expires_at": _iso(session.idle_expires_at),
        "absolute_expires_at": _iso(session.absolute_expires_at),
        "revoked_at": _iso(session.revoked_at),
        "revoked_reason": session.revoked_reason,
        "is_current": session.id == current_session_id,
        "is_active": session.revoked_at is None,
    }


# ---------------------------------------------------------------------------
# Admin device enrollment and lifecycle
# ---------------------------------------------------------------------------


def serialize_admin_device(device: AdminDevice) -> dict[str, Any]:
    return {
        "id": device.id,
        "device_id": device.device_id,
        "label": device.label,
        "platform": device.platform,
        "status": device.status,
        "key_algorithm": device.key_algorithm,
        "hardware_backed": bool(device.hardware_backed),
        "strongbox": bool(device.strongbox),
        "attestation_summary": device.attestation_summary or {},
        "approved_at": _iso(device.approved_at),
        "push_enabled": bool(device.push_enabled),
        "notify_categories": list(device.notify_categories or []),
        "push_token_registered": bool(device.fcm_token),
        "last_used_at": _iso(device.last_used_at),
        "revoked_at": _iso(device.revoked_at),
        "revoked_reason": device.revoked_reason,
        "created_at": _iso(device.created_at),
        "updated_at": _iso(device.updated_at),
    }


def enrollment_canonical(
    *, device_id: str, user_id: str, nonce: str, expires_at: datetime
) -> str:
    expires_epoch = int((_as_utc(expires_at) or utcnow()).timestamp())
    return "\n".join(
        [
            DEVICE_ENROLLMENT_PREFIX,
            device_id,
            user_id,
            nonce,
            str(expires_epoch),
        ]
    )


def start_device_enrollment(
    db: Session,
    user: User,
    *,
    device_id: str,
    label: str,
    platform: str,
    hardware_backed: bool,
    strongbox: bool,
) -> tuple[AdminDevice, str, datetime]:
    settings = get_settings()
    existing = (
        db.query(AdminDevice)
        .filter(AdminDevice.user_id == user.id, AdminDevice.device_id == device_id)
        .first()
    )
    if existing is not None and existing.status == "active":
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="This admin device is already enrolled",
        )
    now = utcnow()
    expires = now + timedelta(
        seconds=max(30, int(settings.admin_device_enrollment_ttl_seconds))
    )
    nonce = secrets.token_urlsafe(32)
    if existing is None:
        existing = AdminDevice(
            user_id=user.id,
            device_id=device_id,
            label=label or "Android device",
            platform=platform or "android",
            status="pending",
        )
        db.add(existing)
    existing.label = (label or "Android device")[:120]
    existing.platform = (platform or "android")[:24]
    existing.hardware_backed = bool(hardware_backed)
    existing.strongbox = bool(strongbox)
    existing.public_key_pem = None
    existing.status = "pending"
    existing.enrollment_nonce = nonce
    existing.enrollment_expires_at = expires
    existing.approved_at = None
    existing.approved_by_user_id = None
    existing.revoked_at = None
    existing.revoked_reason = None
    db.flush()
    canonical = enrollment_canonical(
        device_id=existing.device_id,
        user_id=user.id,
        nonce=nonce,
        expires_at=expires,
    )
    return existing, canonical, expires


def complete_device_enrollment(
    db: Session,
    user: User,
    session: Optional[AuthSession],
    *,
    device_id: str,
    public_key_pem: str,
    signature: str,
    attestation_summary: Optional[dict[str, Any]] = None,
) -> AdminDevice:
    device = (
        db.query(AdminDevice)
        .filter(AdminDevice.user_id == user.id, AdminDevice.device_id == device_id)
        .first()
    )
    if device is None:
        raise HTTPException(status_code=404, detail="Admin device enrollment not found")
    if device.status != "pending" or not device.enrollment_nonce:
        raise HTTPException(status_code=409, detail="Admin device enrollment is not pending")
    expires = _as_utc(device.enrollment_expires_at)
    now = utcnow()
    if expires is None or expires <= now:
        raise HTTPException(status_code=400, detail="Admin device enrollment challenge expired")
    try:
        public_key = serialization.load_pem_public_key(public_key_pem.encode("utf-8"))
    except Exception as exc:  # noqa: BLE001 - invalid user-supplied key
        raise HTTPException(status_code=400, detail="Invalid public key") from exc
    if not isinstance(public_key, ec.EllipticCurvePublicKey) or not isinstance(
        public_key.curve, ec.SECP256R1
    ):
        raise HTTPException(
            status_code=400,
            detail="Admin device key must be an EC P-256 (secp256r1) key",
        )
    canonical = enrollment_canonical(
        device_id=device.device_id,
        user_id=user.id,
        nonce=device.enrollment_nonce,
        expires_at=expires,
    )
    try:
        signature_bytes = _decode_b64(signature)
    except ValueError as exc:
        raise HTTPException(status_code=400, detail="Invalid enrollment signature encoding") from exc
    try:
        public_key.verify(
            signature_bytes,
            canonical.encode("utf-8"),
            ec.ECDSA(hashes.SHA256()),
        )
    except InvalidSignature as exc:
        raise HTTPException(status_code=401, detail="Invalid enrollment signature") from exc

    normalized_pem = public_key.public_bytes(
        serialization.Encoding.PEM,
        serialization.PublicFormat.SubjectPublicKeyInfo,
    ).decode("ascii")
    device.public_key_pem = normalized_pem
    device.key_algorithm = "ES256"
    device.status = "active"
    device.approved_at = now
    device.approved_by_user_id = user.id
    device.enrollment_nonce = None
    device.enrollment_expires_at = None
    device.attestation_summary = dict(attestation_summary or {})
    device.last_used_at = now
    device.revoked_at = None
    device.revoked_reason = None
    if session is not None and session.user_id == user.id:
        session.admin_device_id = device.id
    db.flush()
    return device


def revoke_admin_device(
    db: Session, device: AdminDevice, *, reason: str
) -> int:
    now = utcnow()
    device.status = "revoked"
    device.revoked_at = now
    device.revoked_reason = (reason or "revoked")[:255]
    device.fcm_token = None
    device.fcm_token_updated_at = now
    sessions = (
        db.query(AuthSession)
        .filter(
            AuthSession.admin_device_id == device.id,
            AuthSession.revoked_at.is_(None),
        )
        .all()
    )
    for session in sessions:
        session.revoked_at = now
        session.revoked_reason = "admin_device_revoked"
    db.flush()
    return len(sessions)


# ---------------------------------------------------------------------------
# Biometric step-up challenges
# ---------------------------------------------------------------------------


def _validate_action(action: str) -> str:
    clean = (action or "").strip()
    if not _ACTION_RE.fullmatch(clean):
        raise HTTPException(status_code=400, detail="Invalid step-up action identifier")
    return clean


def step_up_canonical(challenge: StepUpChallenge) -> str:
    expires = _as_utc(challenge.expires_at) or utcnow()
    return "\n".join(
        [
            STEP_UP_CANONICAL_PREFIX,
            challenge.id,
            challenge.nonce,
            challenge.action,
            challenge.target or "",
            challenge.body_hash,
            str(int(expires.timestamp())),
        ]
    )


def serialize_step_up_challenge(challenge: StepUpChallenge) -> dict[str, Any]:
    expires = _as_utc(challenge.expires_at) or utcnow()
    remaining = max(0, int((expires - utcnow()).total_seconds()))
    return {
        "challenge_id": challenge.id,
        "nonce": challenge.nonce,
        "action": challenge.action,
        "target": challenge.target or "",
        "body_sha256": challenge.body_hash,
        "canonical": step_up_canonical(challenge),
        "algorithm": "ES256",
        "expires_at": expires.isoformat(),
        "expires_in": remaining,
        "assertion_header": "X-Admin-Step-Up: <challenge_id>.<base64_signature>",
        "device_header": "X-Admin-Device-Id: <enrolled device id>",
    }


def issue_step_up_challenge(
    db: Session,
    ctx: AuthContext,
    *,
    action: str,
    target: str,
    body_sha256: str,
) -> StepUpChallenge:
    if ctx.session is None:
        raise HTTPException(status_code=403, detail="An admin session is required")
    clean_action = _validate_action(action)
    clean_target = (target or "").strip()[:128]
    clean_hash = (body_sha256 or "").strip().lower()
    if not _SHA256_RE.fullmatch(clean_hash):
        raise HTTPException(
            status_code=400,
            detail="body_sha256 must be a 64-character lowercase hex SHA-256 digest",
        )
    device = None
    if ctx.session.admin_device_id:
        device = db.get(AdminDevice, ctx.session.admin_device_id)
    if (
        device is None
        or device.user_id != ctx.user.id
        or device.status != "active"
        or not device.public_key_pem
    ):
        raise HTTPException(
            status_code=409,
            detail="Enroll an active biometric admin device before requesting step-up",
        )
    settings = get_settings()
    now = utcnow()
    challenge = StepUpChallenge(
        user_id=ctx.user.id,
        session_id=ctx.session.id,
        admin_device_id=device.id,
        action=clean_action,
        target=clean_target,
        body_hash=clean_hash,
        nonce=secrets.token_urlsafe(32),
        expires_at=now
        + timedelta(seconds=max(15, int(settings.admin_step_up_ttl_seconds))),
        created_at=now,
    )
    db.add(challenge)
    db.flush()
    return challenge


def _raise_step_up(
    db: Session,
    ctx: AuthContext,
    *,
    action: str,
    target: str,
    body_sha256: str,
    code: str = "step_up_required",
    message: str = "Biometric step-up required for this action",
) -> None:
    challenge = issue_step_up_challenge(
        db, ctx, action=action, target=target, body_sha256=body_sha256
    )
    payload = serialize_step_up_challenge(challenge)
    db.commit()
    raise HTTPException(
        status_code=status.HTTP_428_PRECONDITION_REQUIRED,
        detail={"code": code, "message": message, "step_up": payload},
    )


def create_step_up_challenge_for_endpoint(
    db: Session,
    ctx: AuthContext,
    *,
    action: str,
    target: str,
    body_sha256: str,
) -> dict[str, Any]:
    check_auth_throttle(db, "admin_step_up", ctx.user.id)
    challenge = issue_step_up_challenge(
        db, ctx, action=action, target=target, body_sha256=body_sha256
    )
    payload = serialize_step_up_challenge(challenge)
    db.commit()
    return payload


def verify_step_up_proof(
    db: Session,
    ctx: AuthContext,
    *,
    action: str,
    target: str,
    body_bytes: bytes,
    step_up_header: Optional[str],
    device_id_header: Optional[str],
) -> StepUpChallenge:
    clean_action = _validate_action(action)
    clean_target = (target or "").strip()[:128]
    body_sha256 = hashlib.sha256(body_bytes or b"").hexdigest()
    if ctx.session is None:
        raise HTTPException(status_code=403, detail="An admin session is required")
    check_auth_throttle(db, "admin_step_up", ctx.user.id)
    if not step_up_header or not device_id_header:
        _raise_step_up(
            db,
            ctx,
            action=clean_action,
            target=clean_target,
            body_sha256=body_sha256,
        )

    assertion = step_up_header.strip()
    if "." not in assertion:
        register_auth_failure(db, "admin_step_up", ctx.user.id)
        raise HTTPException(status_code=401, detail="Malformed step-up assertion")
    challenge_id, signature = assertion.split(".", 1)
    challenge = db.get(StepUpChallenge, challenge_id)
    now = utcnow()
    if challenge is None:
        register_auth_failure(db, "admin_step_up", ctx.user.id)
        raise HTTPException(status_code=401, detail="Unknown step-up challenge")
    if (
        challenge.user_id != ctx.user.id
        or challenge.session_id != ctx.session.id
    ):
        register_auth_failure(db, "admin_step_up", ctx.user.id)
        raise HTTPException(status_code=401, detail="Step-up challenge does not belong to this session")
    if challenge.consumed_at is not None:
        _raise_step_up(
            db,
            ctx,
            action=clean_action,
            target=clean_target,
            body_sha256=body_sha256,
            code="step_up_replayed",
            message="That biometric confirmation was already used. Confirm again.",
        )
    expires = _as_utc(challenge.expires_at)
    if expires is None or expires <= now:
        _raise_step_up(
            db,
            ctx,
            action=clean_action,
            target=clean_target,
            body_sha256=body_sha256,
            code="step_up_expired",
            message="The biometric challenge expired. Confirm again.",
        )
    if (
        challenge.action != clean_action
        or (challenge.target or "") != clean_target
        or challenge.body_hash != body_sha256
    ):
        register_auth_failure(db, "admin_step_up", ctx.user.id)
        raise HTTPException(
            status_code=400,
            detail="Step-up challenge does not match this action, target, or request body",
        )

    device = db.get(AdminDevice, challenge.admin_device_id)
    if (
        device is None
        or device.user_id != ctx.user.id
        or device.status != "active"
        or not device.public_key_pem
        or device.device_id != device_id_header.strip()
    ):
        register_auth_failure(db, "admin_step_up", ctx.user.id)
        raise HTTPException(status_code=401, detail="Step-up device is not active or does not match")
    try:
        public_key = serialization.load_pem_public_key(device.public_key_pem.encode("utf-8"))
        signature_bytes = _decode_b64(signature)
        public_key.verify(
            signature_bytes,
            step_up_canonical(challenge).encode("utf-8"),
            ec.ECDSA(hashes.SHA256()),
        )
    except (ValueError, InvalidSignature):
        record_audit(
            db,
            actor_user_id=ctx.user.id,
            actor_role=ctx.user.role,
            action="auth.admin_step_up_failed",
            resource_type="step_up_challenge",
            resource_id=challenge.id,
            details={"action": clean_action, "target": clean_target},
        )
        db.commit()
        register_auth_failure(db, "admin_step_up", ctx.user.id)
        raise HTTPException(status_code=401, detail="Invalid step-up signature")

    consumed = (
        db.query(StepUpChallenge)
        .filter(
            StepUpChallenge.id == challenge.id,
            StepUpChallenge.consumed_at.is_(None),
        )
        .update({StepUpChallenge.consumed_at: now}, synchronize_session=False)
    )
    if not consumed:
        db.rollback()
        _raise_step_up(
            db,
            ctx,
            action=clean_action,
            target=clean_target,
            body_sha256=body_sha256,
            code="step_up_replayed",
            message="That biometric confirmation was already used. Confirm again.",
        )
    clear_auth_throttle(db, "admin_step_up", ctx.user.id)
    device.last_used_at = now
    record_audit(
        db,
        actor_user_id=ctx.user.id,
        actor_role=ctx.user.role,
        action="auth.admin_step_up_verified",
        resource_type="step_up_challenge",
        resource_id=challenge.id,
        details={
            "action": clean_action,
            "target": clean_target,
            "admin_device_id": device.id,
        },
    )
    db.commit()
    db.refresh(challenge)
    return challenge


def require_admin_step_up(
    db: Session,
    ctx: AuthContext,
    *,
    action: str,
    target: str,
    body_bytes: bytes,
    request_headers: Any,
) -> Optional[StepUpChallenge]:
    """Env-bind a high-risk endpoint. Legacy stateless web tokens are exempt.

    The Android admin app always uses revocable session tokens (sid claim), so
    those requests must present a valid biometric-signed challenge. Legacy web
    dashboard tokens have no session and remain accepted until the dashboard is
    migrated in the same rollout.
    """
    if ctx.session is None:
        return None
    return verify_step_up_proof(
        db,
        ctx,
        action=action,
        target=target,
        body_bytes=body_bytes,
        step_up_header=request_headers.get("x-admin-step-up"),
        device_id_header=request_headers.get("x-admin-device-id"),
    )
