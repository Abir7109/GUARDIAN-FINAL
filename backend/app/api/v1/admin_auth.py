from __future__ import annotations

from datetime import datetime, timezone

from fastapi import APIRouter, Depends, HTTPException, Request, status
from sqlalchemy import func
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.database import get_db
from app.core.permissions import is_elevated_role
from app.core.rate_limit import auth_rate_limiter, rate_limit_by_ip
from app.core.security import (
    AuthContext,
    create_admin_mfa_token,
    get_admin_context,
    verify_password,
)
from app.models.entities import (
    AdminDevice,
    AdminMfaCredential,
    AdminRecoveryCode,
    AuthSession,
    User,
)
from app.schemas.admin_auth import (
    AdminDeviceEnrollCompleteRequest,
    AdminDeviceEnrollStartRequest,
    AdminLoginRequest,
    AdminMfaTokenRequest,
    AdminMfaVerifyRequest,
    AdminPushTokenRequest,
    AdminRefreshRequest,
    StepUpChallengeRequest,
)
from app.services import admin_auth as admin_auth_service
from app.services.audit import record_audit

router = APIRouter(prefix="/admin/auth", tags=["Admin Authentication"])


def _client_meta(request: Request) -> tuple[str | None, str | None]:
    ip = request.client.host if request.client else None
    return ip, request.headers.get("user-agent")


def _active_device_count(db: Session, user_id: str) -> int:
    return int(
        db.query(AdminDevice)
        .filter(
            AdminDevice.user_id == user_id,
            AdminDevice.status == "active",
        )
        .count()
    )


def _session_response(
    db: Session,
    user: User,
    session: AuthSession,
    access: str,
    refresh: str,
    expires_in: int,
    *,
    method: str,
    recovery_codes: list[str] | None = None,
) -> dict:
    profile = user.profile
    return {
        "access_token": access,
        "refresh_token": refresh,
        "token_type": "bearer",
        "expires_in": expires_in,
        "session_id": session.id,
        "user_id": user.id,
        "email": user.email,
        "full_name": profile.full_name if profile is not None else user.email,
        "role": user.role,
        "preferred_language": profile.preferred_language if profile is not None else "en",
        "mfa_method": method,
        "recovery_codes": recovery_codes,
        "device_enrollment_required": _active_device_count(db, user.id) == 0,
        "session": admin_auth_service.serialize_session(session, session.id),
    }


def _record_mfa_failure(
    db: Session,
    user: User,
    *,
    reason: str,
) -> None:
    record_audit(
        db,
        actor_user_id=user.id,
        actor_role=user.role,
        action="auth.admin_mfa_failed",
        resource_type="user",
        resource_id=user.id,
        details={"reason": reason},
    )
    admin_auth_service.register_auth_failure(db, "admin_mfa", user.id)


def _complete_password_login(
    db: Session,
    request: Request,
    user: User,
    credential: AdminMfaCredential | None,
    *,
    totp_code: str | None,
    recovery_code: str | None,
    device_id: str | None,
) -> dict:
    admin_auth_service.check_auth_throttle(db, "admin_mfa", user.id)
    if credential is None or not credential.is_confirmed:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="TOTP setup has not been completed. Start MFA setup first.",
        )
    if not totp_code and not recovery_code:
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Authenticator code is required",
        )
    method = ""
    if totp_code and admin_auth_service.consume_totp_login(credential, totp_code):
        method = "totp"
    elif recovery_code and admin_auth_service.consume_recovery_code(
        db, user.id, recovery_code
    ):
        method = "recovery_code"
    else:
        _record_mfa_failure(db, user, reason="invalid_code")
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid authenticator or recovery code",
        )

    ip, user_agent = _client_meta(request)
    admin_auth_service.clear_auth_throttle(db, "admin_login", user.email.lower())
    admin_auth_service.clear_auth_throttle(db, "admin_mfa", user.id)
    session, access, refresh, expires_in = admin_auth_service.create_admin_session(
        db,
        user,
        device_id=device_id,
        ip=ip,
        user_agent=user_agent,
    )
    user.last_login_at = datetime.now(timezone.utc)
    record_audit(
        db,
        actor_user_id=user.id,
        actor_role=user.role,
        action="auth.admin_login",
        resource_type="auth_session",
        resource_id=session.id,
        details={
            "method": method,
            "mfa_method": method,
            "session_id": session.id,
            "admin_device_id": session.admin_device_id,
        },
    )
    db.commit()
    return _session_response(
        db,
        user,
        session,
        access,
        refresh,
        expires_in,
        method=method,
    )


@router.post("/login")
def admin_login(
    body: AdminLoginRequest,
    request: Request,
    db: Session = Depends(get_db),
    _: None = Depends(rate_limit_by_ip(auth_rate_limiter, "admin_login")),
):
    email = body.email.lower()
    admin_auth_service.check_auth_throttle(db, "admin_login", email)
    user = db.query(User).filter(func.lower(User.email) == email).first()
    eligible = (
        user is not None
        and is_elevated_role(user.role)
        and user.is_active
        and user.deleted_at is None
        and verify_password(body.password, user.password_hash)
    )
    if not eligible:
        record_audit(
            db,
            actor_user_id=user.id if user is not None else None,
            actor_role=user.role if user is not None else "anonymous",
            action="auth.admin_login_failed",
            resource_type="user",
            resource_id=user.id if user is not None else None,
            details={"email": email, "reason": "invalid_credentials"},
        )
        admin_auth_service.register_auth_failure(db, "admin_login", email)
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid email or password",
        )

    credential = admin_auth_service.get_mfa_credential(db, user.id)
    if credential is None or not credential.is_confirmed:
        mfa_token, expires_in = create_admin_mfa_token(
            user.id, user.role, int(user.auth_epoch or 0)
        )
        record_audit(
            db,
            actor_user_id=user.id,
            actor_role=user.role,
            action="auth.admin_mfa_setup_required",
            resource_type="user",
            resource_id=user.id,
        )
        db.commit()
        return {
            "mfa_required": True,
            "totp_enrolled": False,
            "setup_required": True,
            "mfa_token": mfa_token,
            "expires_in": expires_in,
        }

    if not body.totp_code and not body.recovery_code:
        mfa_token, expires_in = create_admin_mfa_token(
            user.id, user.role, int(user.auth_epoch or 0)
        )
        record_audit(
            db,
            actor_user_id=user.id,
            actor_role=user.role,
            action="auth.admin_mfa_required",
            resource_type="user",
            resource_id=user.id,
        )
        db.commit()
        return {
            "mfa_required": True,
            "totp_enrolled": True,
            "setup_required": False,
            "mfa_token": mfa_token,
            "expires_in": expires_in,
        }

    return _complete_password_login(
        db,
        request,
        user,
        credential,
        totp_code=body.totp_code,
        recovery_code=body.recovery_code,
        device_id=body.device_id,
    )


@router.post("/mfa/setup")
def admin_mfa_setup(
    body: AdminMfaTokenRequest,
    db: Session = Depends(get_db),
):
    user = admin_auth_service.user_from_mfa_token(db, body.mfa_token)
    credential = admin_auth_service.get_mfa_credential(db, user.id)
    if credential is not None and credential.is_confirmed:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="TOTP is already configured. Use the recovery process to reset it.",
        )
    secret, uri = admin_auth_service.start_totp_enrollment(db, user)
    record_audit(
        db,
        actor_user_id=user.id,
        actor_role=user.role,
        action="auth.admin_mfa_setup_started",
        resource_type="user",
        resource_id=user.id,
    )
    db.commit()
    return {
        "secret": secret,
        "otpauth_uri": uri,
        "algorithm": "SHA1",
        "digits": 6,
        "period": 30,
        "issuer": "Guardian Admin",
        "account": user.email,
        "message": "Add this secret to an authenticator app, then verify a 6-digit code.",
    }


@router.post("/mfa/verify")
def admin_mfa_verify(
    body: AdminMfaVerifyRequest,
    request: Request,
    db: Session = Depends(get_db),
):
    user = admin_auth_service.user_from_mfa_token(db, body.mfa_token)
    admin_auth_service.check_auth_throttle(db, "admin_mfa", user.id)
    credential = admin_auth_service.get_mfa_credential(db, user.id)
    if credential is None:
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="MFA setup has not been started",
        )

    recovery_codes: list[str] | None = None
    if not credential.is_confirmed:
        if not body.totp_code:
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Authenticator code is required to finish setup",
            )
        if not admin_auth_service.confirm_totp_enrollment(
            db, user, credential, body.totp_code
        ):
            _record_mfa_failure(db, user, reason="invalid_setup_code")
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Invalid authenticator code",
            )
        recovery_codes = admin_auth_service.replace_recovery_codes(db, user.id)
        method = "totp_setup"
    else:
        if not body.totp_code and not body.recovery_code:
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Authenticator or recovery code is required",
            )
        if body.totp_code and admin_auth_service.consume_totp_login(
            credential, body.totp_code
        ):
            method = "totp"
        elif body.recovery_code and admin_auth_service.consume_recovery_code(
            db, user.id, body.recovery_code
        ):
            method = "recovery_code"
        else:
            _record_mfa_failure(db, user, reason="invalid_code")
            raise HTTPException(
                status_code=status.HTTP_401_UNAUTHORIZED,
                detail="Invalid authenticator or recovery code",
            )

    ip, user_agent = _client_meta(request)
    admin_auth_service.clear_auth_throttle(db, "admin_login", user.email.lower())
    admin_auth_service.clear_auth_throttle(db, "admin_mfa", user.id)
    session, access, refresh, expires_in = admin_auth_service.create_admin_session(
        db,
        user,
        device_id=body.device_id,
        ip=ip,
        user_agent=user_agent,
    )
    user.last_login_at = datetime.now(timezone.utc)
    record_audit(
        db,
        actor_user_id=user.id,
        actor_role=user.role,
        action="auth.admin_login",
        resource_type="auth_session",
        resource_id=session.id,
        details={
            "method": method,
            "mfa_method": method,
            "session_id": session.id,
            "admin_device_id": session.admin_device_id,
            "recovery_codes_issued": bool(recovery_codes),
        },
    )
    if recovery_codes:
        record_audit(
            db,
            actor_user_id=user.id,
            actor_role=user.role,
            action="auth.admin_recovery_codes_issued",
            resource_type="user",
            resource_id=user.id,
            details={"count": len(recovery_codes)},
        )
    db.commit()
    return _session_response(
        db,
        user,
        session,
        access,
        refresh,
        expires_in,
        method=method,
        recovery_codes=recovery_codes,
    )


@router.post("/refresh")
def admin_refresh(
    body: AdminRefreshRequest,
    db: Session = Depends(get_db),
):
    session, user, access, refresh, expires_in = admin_auth_service.rotate_admin_session(
        db, body.refresh_token
    )
    record_audit(
        db,
        actor_user_id=user.id,
        actor_role=user.role,
        action="auth.admin_session_refreshed",
        resource_type="auth_session",
        resource_id=session.id,
    )
    db.commit()
    return _session_response(
        db,
        user,
        session,
        access,
        refresh,
        expires_in,
        method="refresh",
    )


@router.post("/logout")
def admin_logout(
    ctx: AuthContext = Depends(get_admin_context),
    db: Session = Depends(get_db),
):
    session = ctx.session
    changed = admin_auth_service.revoke_session(session, "logout")
    record_audit(
        db,
        actor_user_id=ctx.user.id,
        actor_role=ctx.user.role,
        action="auth.admin_logout",
        resource_type="auth_session",
        resource_id=session.id,
        details={"changed": changed},
    )
    db.commit()
    return {"status": "logged_out", "session_id": session.id}


@router.post("/logout-all")
def admin_logout_all(
    ctx: AuthContext = Depends(get_admin_context),
    db: Session = Depends(get_db),
):
    count = admin_auth_service.revoke_user_admin_sessions(
        db, ctx.user.id, reason="logout_all"
    )
    ctx.user.auth_epoch = int(ctx.user.auth_epoch or 0) + 1
    record_audit(
        db,
        actor_user_id=ctx.user.id,
        actor_role=ctx.user.role,
        action="auth.admin_logout_all",
        resource_type="user",
        resource_id=ctx.user.id,
        details={"sessions_revoked": count},
    )
    db.commit()
    return {"status": "logged_out_all", "sessions_revoked": count}


@router.get("/me")
def admin_me(
    ctx: AuthContext = Depends(get_admin_context),
    db: Session = Depends(get_db),
):
    user = ctx.user
    profile = user.profile
    credential = admin_auth_service.get_mfa_credential(db, user.id)
    remaining_recovery = (
        db.query(AdminRecoveryCode)
        .filter(
            AdminRecoveryCode.user_id == user.id,
            AdminRecoveryCode.used_at.is_(None),
        )
        .count()
    )
    active_sessions = (
        db.query(AuthSession)
        .filter(AuthSession.user_id == user.id, AuthSession.revoked_at.is_(None))
        .count()
    )
    devices = (
        db.query(AdminDevice)
        .filter(AdminDevice.user_id == user.id, AdminDevice.status == "active")
        .order_by(AdminDevice.created_at.desc())
        .all()
    )
    return {
        "user_id": user.id,
        "email": user.email,
        "full_name": profile.full_name if profile is not None else user.email,
        "role": user.role,
        "preferred_language": profile.preferred_language if profile is not None else "en",
        "must_change_password": bool(user.must_change_password),
        "mfa_enrolled": bool(credential is not None and credential.is_confirmed),
        "mfa_confirmed_at": admin_auth_service._iso(credential.confirmed_at)
        if credential is not None
        else None,
        "recovery_codes_remaining": int(remaining_recovery or 0),
        "active_sessions": int(active_sessions or 0),
        "active_admin_devices": len(devices),
        "device_enrollment_required": len(devices) == 0,
        "current_session": admin_auth_service.serialize_session(session=ctx.session, current_session_id=ctx.session_id),
        "devices": [admin_auth_service.serialize_admin_device(item) for item in devices],
    }


@router.get("/sessions")
def admin_list_sessions(
    ctx: AuthContext = Depends(get_admin_context),
    db: Session = Depends(get_db),
):
    rows = (
        db.query(AuthSession)
        .filter(AuthSession.user_id == ctx.user.id)
        .order_by(AuthSession.created_at.desc())
        .limit(100)
        .all()
    )
    return {
        "sessions": [
            admin_auth_service.serialize_session(row, ctx.session_id) for row in rows
        ]
    }


@router.delete("/sessions/{session_id}")
def admin_revoke_session(
    session_id: str,
    ctx: AuthContext = Depends(get_admin_context),
    db: Session = Depends(get_db),
):
    target = db.get(AuthSession, session_id)
    if target is None or target.user_id != ctx.user.id:
        raise HTTPException(status_code=404, detail="Admin session not found")
    changed = admin_auth_service.revoke_session(target, "revoked_by_admin")
    record_audit(
        db,
        actor_user_id=ctx.user.id,
        actor_role=ctx.user.role,
        action="auth.admin_session_revoked",
        resource_type="auth_session",
        resource_id=target.id,
        details={"changed": changed, "was_current": target.id == ctx.session_id},
    )
    db.commit()
    return {
        "status": "revoked",
        "session_id": target.id,
        "changed": changed,
    }


@router.post("/devices/enroll/start")
def admin_device_enroll_start(
    body: AdminDeviceEnrollStartRequest,
    ctx: AuthContext = Depends(get_admin_context),
    db: Session = Depends(get_db),
):
    device, canonical, expires = admin_auth_service.start_device_enrollment(
        db,
        ctx.user,
        device_id=body.device_id,
        label=body.label or "Android device",
        platform=body.platform,
        hardware_backed=body.hardware_backed,
        strongbox=body.strongbox,
    )
    record_audit(
        db,
        actor_user_id=ctx.user.id,
        actor_role=ctx.user.role,
        action="auth.admin_device_enrollment_started",
        resource_type="admin_device",
        resource_id=device.id,
        details={
            "device_id": device.device_id,
            "label": device.label,
            "hardware_backed": device.hardware_backed,
            "strongbox": device.strongbox,
            "app_version": body.app_version,
        },
    )
    db.commit()
    remaining = max(0, int((expires - datetime.now(timezone.utc)).total_seconds()))
    return {
        "device_record_id": device.id,
        "device_id": device.device_id,
        "enrollment_id": device.id,
        "canonical": canonical,
        "algorithm": "ES256",
        "signature_encoding": "base64",
        "expires_at": expires.isoformat(),
        "expires_in": remaining,
    }


@router.post("/devices/enroll/complete")
def admin_device_enroll_complete(
    body: AdminDeviceEnrollCompleteRequest,
    ctx: AuthContext = Depends(get_admin_context),
    db: Session = Depends(get_db),
):
    device = admin_auth_service.complete_device_enrollment(
        db,
        ctx.user,
        ctx.session,
        device_id=body.device_id,
        public_key_pem=body.public_key_pem,
        signature=body.signature,
        attestation_summary=body.attestation_summary,
    )
    record_audit(
        db,
        actor_user_id=ctx.user.id,
        actor_role=ctx.user.role,
        action="auth.admin_device_enrolled",
        resource_type="admin_device",
        resource_id=device.id,
        details={
            "device_id": device.device_id,
            "label": device.label,
            "key_algorithm": device.key_algorithm,
            "hardware_backed": device.hardware_backed,
            "strongbox": device.strongbox,
        },
    )
    db.commit()
    db.refresh(device)
    return {
        "status": "active",
        "session_bound": True,
        "device": admin_auth_service.serialize_admin_device(device),
    }


@router.get("/devices")
def admin_list_devices(
    ctx: AuthContext = Depends(get_admin_context),
    db: Session = Depends(get_db),
):
    rows = (
        db.query(AdminDevice)
        .filter(AdminDevice.user_id == ctx.user.id)
        .order_by(AdminDevice.created_at.desc())
        .all()
    )
    return {"devices": [admin_auth_service.serialize_admin_device(row) for row in rows]}


def _owned_admin_device(db: Session, user_id: str, device_record_id: str) -> AdminDevice:
    device = db.get(AdminDevice, device_record_id)
    if device is None or device.user_id != user_id:
        raise HTTPException(status_code=404, detail="Admin device not found")
    return device


@router.post("/devices/{device_record_id}/push-token")
def admin_register_push_token(
    device_record_id: str,
    body: AdminPushTokenRequest,
    ctx: AuthContext = Depends(get_admin_context),
    db: Session = Depends(get_db),
):
    device = _owned_admin_device(db, ctx.user.id, device_record_id)
    if device.status != "active":
        raise HTTPException(
            status_code=status.HTTP_409_CONFLICT,
            detail="Push tokens can only be registered for an active admin device",
        )
    now = datetime.now(timezone.utc)
    device.fcm_token = body.fcm_token
    device.fcm_token_updated_at = now
    device.push_enabled = bool(body.push_enabled)
    if body.notify_categories is not None:
        device.notify_categories = body.notify_categories
    record_audit(
        db,
        actor_user_id=ctx.user.id,
        actor_role=ctx.user.role,
        action="auth.admin_push_token_updated",
        resource_type="admin_device",
        resource_id=device.id,
        details={
            "push_enabled": device.push_enabled,
            "notify_categories": device.notify_categories,
        },
    )
    db.commit()
    db.refresh(device)
    return {"device": admin_auth_service.serialize_admin_device(device)}


@router.delete("/devices/{device_record_id}")
def admin_revoke_device(
    device_record_id: str,
    ctx: AuthContext = Depends(get_admin_context),
    db: Session = Depends(get_db),
):
    device = _owned_admin_device(db, ctx.user.id, device_record_id)
    sessions_revoked = admin_auth_service.revoke_admin_device(
        db, device, reason="revoked_by_admin"
    )
    record_audit(
        db,
        actor_user_id=ctx.user.id,
        actor_role=ctx.user.role,
        action="auth.admin_device_revoked",
        resource_type="admin_device",
        resource_id=device.id,
        details={
            "device_id": device.device_id,
            "sessions_revoked": sessions_revoked,
        },
    )
    db.commit()
    db.refresh(device)
    return {
        "status": "revoked",
        "sessions_revoked": sessions_revoked,
        "device": admin_auth_service.serialize_admin_device(device),
    }


@router.post("/step-up/challenge")
def admin_step_up_challenge(
    body: StepUpChallengeRequest,
    ctx: AuthContext = Depends(get_admin_context),
    db: Session = Depends(get_db),
):
    return admin_auth_service.create_step_up_challenge_for_endpoint(
        db,
        ctx,
        action=body.action,
        target=body.target,
        body_sha256=body.body_sha256.lower(),
    )
