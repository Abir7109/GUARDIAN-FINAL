from __future__ import annotations

import base64
import hashlib
import secrets
from dataclasses import dataclass
from datetime import datetime, timedelta, timezone
from typing import Any, Optional

import bcrypt
import jwt
from cryptography.fernet import Fernet, InvalidToken
from fastapi import Depends, HTTPException, status
from fastapi.security import HTTPAuthorizationCredentials, HTTPBearer
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.database import get_db
from app.core.permissions import (
    is_elevated_role,
    role_has_permission,
    role_satisfies,
)

bearer_scheme = HTTPBearer(auto_error=False)


def _utcnow() -> datetime:
    return datetime.now(timezone.utc)


def _as_utc(value: Optional[datetime]) -> Optional[datetime]:
    if value is None:
        return None
    return value if value.tzinfo is not None else value.replace(tzinfo=timezone.utc)


def hash_password(password: str) -> str:
    salt = bcrypt.gensalt(rounds=12)
    return bcrypt.hashpw(password.encode("utf-8"), salt).decode("utf-8")


def verify_password(plain_password: str, password_hash: str) -> bool:
    try:
        return bcrypt.checkpw(
            plain_password.encode("utf-8"),
            password_hash.encode("utf-8"),
        )
    except Exception:
        return False


def _get_fernet() -> Fernet:
    settings = get_settings()
    if settings.field_encryption_key:
        return Fernet(settings.field_encryption_key.encode("utf-8"))
    # Derive valid 32-byte URL-safe base64 key from jwt_secret for local/test usage
    digest = hashlib.sha256(settings.jwt_secret.encode("utf-8")).digest()
    key = base64.urlsafe_b64encode(digest)
    return Fernet(key)


def encrypt_sensitive(value: Optional[str]) -> Optional[str]:
    if not value:
        return None
    token = _get_fernet().encrypt(value.encode("utf-8"))
    return token.decode("utf-8")


def decrypt_sensitive(token: Optional[str]) -> Optional[str]:
    if not token:
        return None
    try:
        return _get_fernet().decrypt(token.encode("utf-8")).decode("utf-8")
    except InvalidToken:
        return None


def mask_imei(imei: Optional[str]) -> Optional[str]:
    if not imei:
        return None
    clean = "".join(ch for ch in imei if ch.isdigit())
    if len(clean) < 4:
        return "****"
    return f"{'*' * (len(clean) - 4)}{clean[-4:]}"


def _encode_token(
    *,
    user_id: str,
    role: str,
    auth_epoch: int,
    token_type: str,
    expires_at: datetime,
    jti: str,
    session_id: Optional[str] = None,
    device_id: Optional[str] = None,
) -> str:
    settings = get_settings()
    now = _utcnow()
    payload: dict[str, Any] = {
        "sub": user_id,
        "role": role,
        "type": token_type,
        "ep": int(auth_epoch or 0),
        "iat": int(now.timestamp()),
        "exp": int(expires_at.timestamp()),
        "jti": jti,
    }
    if session_id:
        payload["sid"] = session_id
    if device_id:
        payload["dev"] = device_id
    return jwt.encode(payload, settings.jwt_secret, algorithm=settings.jwt_algorithm)


def create_access_token(user_id: str, role: str, auth_epoch: int = 0) -> str:
    settings = get_settings()
    return _encode_token(
        user_id=user_id,
        role=role,
        auth_epoch=auth_epoch,
        token_type="access",
        expires_at=_utcnow() + timedelta(minutes=settings.access_token_expire_minutes),
        jti=secrets.token_hex(12),
    )


def create_refresh_token(user_id: str, role: str, auth_epoch: int = 0) -> str:
    settings = get_settings()
    return _encode_token(
        user_id=user_id,
        role=role,
        auth_epoch=auth_epoch,
        token_type="refresh",
        expires_at=_utcnow() + timedelta(days=settings.refresh_token_expire_days),
        jti=secrets.token_hex(16),
    )


def create_admin_access_token(
    user_id: str,
    role: str,
    auth_epoch: int,
    *,
    session_id: Optional[str] = None,
    device_id: Optional[str] = None,
) -> tuple[str, int]:
    settings = get_settings()
    expires_in = max(60, int(settings.admin_access_token_expire_minutes) * 60)
    token = _encode_token(
        user_id=user_id,
        role=role,
        auth_epoch=auth_epoch,
        token_type="access",
        expires_at=_utcnow() + timedelta(seconds=expires_in),
        jti=secrets.token_hex(16),
        session_id=session_id,
        device_id=device_id,
    )
    return token, expires_in


def create_admin_refresh_token(
    user_id: str,
    role: str,
    auth_epoch: int,
    *,
    session_id: str,
    device_id: Optional[str],
    jti: str,
    expires_at: datetime,
) -> str:
    return _encode_token(
        user_id=user_id,
        role=role,
        auth_epoch=auth_epoch,
        token_type="admin_refresh",
        expires_at=expires_at,
        jti=jti,
        session_id=session_id,
        device_id=device_id,
    )


def create_admin_mfa_token(user_id: str, role: str, auth_epoch: int) -> tuple[str, int]:
    settings = get_settings()
    expires_in = max(60, int(settings.admin_mfa_token_expire_minutes) * 60)
    token = _encode_token(
        user_id=user_id,
        role=role,
        auth_epoch=auth_epoch,
        token_type="admin_mfa",
        expires_at=_utcnow() + timedelta(seconds=expires_in),
        jti=secrets.token_hex(16),
    )
    return token, expires_in


def decode_token(token: str, expected_type: str = "access") -> dict[str, Any]:
    settings = get_settings()
    try:
        payload = jwt.decode(token, settings.jwt_secret, algorithms=[settings.jwt_algorithm])
    except jwt.ExpiredSignatureError as exc:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Authentication token expired",
        ) from exc
    except jwt.InvalidTokenError as exc:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid authentication token",
        ) from exc

    if payload.get("type") != expected_type:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid token type",
        )
    return payload


@dataclass
class AuthContext:
    user: Any
    payload: dict[str, Any]
    session: Any = None
    session_id: Optional[str] = None
    device_id: Optional[str] = None


def _validate_auth_epoch(user: Any, payload: dict[str, Any]) -> None:
    if "ep" not in payload or int(payload.get("ep", -1)) != int(user.auth_epoch or 0):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Session is no longer valid. Please sign in again.",
        )


def get_auth_context(
    credentials: Optional[HTTPAuthorizationCredentials] = Depends(bearer_scheme),
    db: Session = Depends(get_db),
) -> AuthContext:
    from app.models.entities import AuthSession, User

    if credentials is None:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Missing bearer authorization header",
        )
    payload = decode_token(credentials.credentials, expected_type="access")
    user = db.get(User, payload.get("sub"))
    if user is None or not user.is_active or user.deleted_at is not None:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="User account inactive or not found",
        )
    _validate_auth_epoch(user, payload)

    session_id = payload.get("sid")
    if not session_id:
        return AuthContext(user=user, payload=payload)

    if not is_elevated_role(user.role):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Admin session is not valid for this account",
        )
    session = db.get(AuthSession, session_id)
    now = _utcnow()
    if (
        session is None
        or session.revoked_at is not None
        or session.user_id != user.id
    ):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Admin session revoked or not found",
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
    claimed_device = payload.get("dev")
    if claimed_device and claimed_device != session.admin_device_id:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Admin session device no longer matches. Please sign in again.",
        )
    return AuthContext(
        user=user,
        payload=payload,
        session=session,
        session_id=session.id,
        device_id=session.admin_device_id,
    )


def get_current_user(context: AuthContext = Depends(get_auth_context)):
    return context.user


def get_admin_context(context: AuthContext = Depends(get_auth_context)) -> AuthContext:
    """Require a revocable admin-app session (legacy stateless tokens rejected)."""
    if context.session_id is None or not is_elevated_role(context.user.role):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="An enrolled Guardian Admin session is required",
        )
    return context


def get_elevated_auth_context(
    context: AuthContext = Depends(get_auth_context),
) -> AuthContext:
    """Require an elevated admin token, accepting both legacy web and admin-app sessions."""
    if not is_elevated_role(context.user.role):
        raise HTTPException(
            status_code=status.HTTP_403_FORBIDDEN,
            detail="An elevated Guardian admin account is required",
        )
    return context


def require_roles(*allowed_roles: str):
    def dependency(user=Depends(get_current_user)):
        if not role_satisfies(user.role, allowed_roles):
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail=f"Requires role in {list(allowed_roles)}",
            )
        return user

    return dependency


def require_permission(permission: str):
    def dependency(user=Depends(get_current_user)):
        if not role_has_permission(user.role, permission):
            raise HTTPException(
                status_code=status.HTTP_403_FORBIDDEN,
                detail=f"Missing permission: {permission}",
            )
        return user

    return dependency
