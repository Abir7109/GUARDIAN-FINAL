from __future__ import annotations

import base64
import json
import logging
import threading
import time
from typing import Any, Iterable, Optional

import httpx
from google.auth.transport.requests import Request as GoogleAuthRequest
from google.oauth2 import service_account

from app.core.config import get_settings

logger = logging.getLogger(__name__)

_FCM_SCOPE = "https://www.googleapis.com/auth/firebase.messaging"
_FCM_ENDPOINT = "https://fcm.googleapis.com/v1/projects/{project_id}/messages:send"
_TOKEN_CACHE_SECONDS = 50 * 60

_lock = threading.Lock()
_cached_credentials: Any = None
_cached_access_token: Optional[str] = None
_cached_token_expiry: float = 0.0


class PushResult(dict):
    @property
    def sent(self) -> int:
        return int(self.get("sent", 0))

    @property
    def failed(self) -> int:
        return int(self.get("failed", 0))

    @property
    def invalid_tokens(self) -> list[str]:
        return list(self.get("invalid_tokens", []))


def is_configured() -> bool:
    return get_settings().fcm_configured


def _load_credentials() -> Any:
    global _cached_credentials
    if _cached_credentials is not None:
        return _cached_credentials
    settings = get_settings()
    raw = settings.fcm_service_account_json.strip()
    if not raw:
        raise RuntimeError("FCM service account is not configured")
    if raw.startswith("{"):
        info = json.loads(raw)
    else:
        info = json.loads(base64.b64decode(raw).decode("utf-8"))
    _cached_credentials = service_account.Credentials.from_service_account_info(
        info,
        scopes=[_FCM_SCOPE],
    )
    return _cached_credentials


def _access_token() -> str:
    global _cached_access_token, _cached_token_expiry
    with _lock:
        now = time.time()
        if _cached_access_token and now < _cached_token_expiry:
            return _cached_access_token
        credentials = _load_credentials()
        if not credentials.valid:
            credentials.refresh(GoogleAuthRequest())
        _cached_access_token = credentials.token
        _cached_token_expiry = now + _TOKEN_CACHE_SECONDS
        return _cached_access_token or ""


def _stringify(data: Optional[dict[str, Any]]) -> dict[str, str]:
    return {str(key): str(value) for key, value in (data or {}).items()}


def _send_one(
    client: httpx.Client,
    project_id: str,
    access_token: str,
    token: str,
    payload: dict[str, Any],
) -> tuple[bool, bool]:
    """Return (delivered, token_is_invalid)."""
    body = {"message": {"token": token, **payload}}
    try:
        response = client.post(
            _FCM_ENDPOINT.format(project_id=project_id),
            headers={
                "Authorization": f"Bearer {access_token}",
                "Content-Type": "application/json",
            },
            json=body,
            timeout=15.0,
        )
    except httpx.HTTPError:
        logger.warning("FCM delivery request failed", exc_info=True)
        return False, False

    if response.status_code < 300:
        return True, False

    invalid = False
    try:
        error = response.json().get("error", {})
        details = error.get("details") or []
        reason = error.get("status", "")
        invalid = response.status_code == 404 or reason in {
            "NOT_FOUND",
            "UNREGISTERED",
            "INVALID_ARGUMENT",
        }
        invalid = invalid or any(
            detail.get("errorCode") in {"UNREGISTERED", "INVALID_ARGUMENT"}
            for detail in details
            if isinstance(detail, dict)
        )
    except Exception:  # noqa: BLE001 - best-effort error inspection
        invalid = response.status_code == 404
    logger.info(
        "FCM delivery rejected: status=%s invalid_token=%s",
        response.status_code,
        invalid,
    )
    return False, invalid


def send_to_tokens(
    tokens: Iterable[str],
    *,
    title: Optional[str] = None,
    body: Optional[str] = None,
    data: Optional[dict[str, Any]] = None,
    high_priority: bool = True,
) -> PushResult:
    """Send an FCM message to each token. Never raises for delivery failures."""
    cleaned = sorted({token.strip() for token in tokens if token and token.strip()})
    result = PushResult(sent=0, failed=0, invalid_tokens=[], skipped=0)
    if not cleaned:
        return result
    if not is_configured():
        result["skipped"] = len(cleaned)
        result["reason"] = "fcm_not_configured"
        return result

    settings = get_settings()
    payload_data = _stringify(data)
    if title is not None and body is not None:
        # Data-only messages: the app renders the notification itself so the
        # system tray and the in-app inbox fallback never show it twice.
        payload_data["title"] = title
        payload_data["body"] = body
    payload: dict[str, Any] = {
        "data": payload_data,
        "android": {"priority": "HIGH" if high_priority else "NORMAL"},
    }
    if title is None or body is None:
        payload["android"]["ttl"] = "600s"

    try:
        access_token = _access_token()
    except Exception:  # noqa: BLE001 - misconfiguration must not break admin API
        logger.warning("FCM credentials unavailable", exc_info=True)
        result["failed"] = len(cleaned)
        result["reason"] = "fcm_credentials_error"
        return result

    with httpx.Client() as client:
        for token in cleaned:
            delivered, invalid = _send_one(
                client,
                settings.fcm_project_id.strip(),
                access_token,
                token,
                payload,
            )
            if delivered:
                result["sent"] += 1
            else:
                result["failed"] += 1
                if invalid:
                    result["invalid_tokens"].append(token)
    return result
