from __future__ import annotations

import json
import secrets
import threading
from datetime import datetime, timedelta, timezone
from pathlib import Path
from typing import Optional

from fastapi import APIRouter, Depends, Header, HTTPException, Query, status
from sqlalchemy import delete, select
from sqlalchemy.orm import Session

from app.core.config import get_settings
from app.core.database import get_db
from app.core.security import require_roles
from app.models.entities import DeviceLog, User, utcnow
from app.schemas.dto import (
    DeviceLogBatchInput,
    DeviceLogIngestResponse,
    DeviceLogListResponse,
    DeviceLogResponse,
)

router = APIRouter(prefix="/diagnostics", tags=["Tester diagnostics"])

_file_lock = threading.Lock()
MAX_METADATA_KEYS = 25
MAX_METADATA_VALUE = 800
ALLOWED_LEVELS = {"debug", "info", "warn", "error"}


def _as_utc(value: datetime | None) -> datetime | None:
    if value is None:
        return None
    return value if value.tzinfo else value.replace(tzinfo=timezone.utc)


def _verify_ingest_key(
    x_guard_log_key: Optional[str] = Header(default=None, alias="X-Guard-Log-Key"),
) -> None:
    settings = get_settings()
    expected = settings.guard_log_ingest_key.strip()
    if not expected:
        if settings.is_production:
            raise HTTPException(
                status_code=status.HTTP_503_SERVICE_UNAVAILABLE,
                detail="Device log ingest is not configured",
            )
        return
    if not x_guard_log_key or not secrets.compare_digest(x_guard_log_key, expected):
        raise HTTPException(
            status_code=status.HTTP_401_UNAUTHORIZED,
            detail="Invalid device log key",
        )


def _sanitize_metadata(raw: dict[str, str]) -> dict[str, str]:
    cleaned: dict[str, str] = {}
    for key, value in list(raw.items())[:MAX_METADATA_KEYS]:
        cleaned[str(key)[:80]] = str(value)[:MAX_METADATA_VALUE]
    return cleaned


def _append_to_file(rows: list[DeviceLog]) -> Optional[str]:
    settings = get_settings()
    if not settings.device_log_ingest_enabled:
        return None
    if not rows:
        return None
    directory = Path(settings.device_log_dir)
    try:
        directory.mkdir(parents=True, exist_ok=True)
        day = datetime.now(timezone.utc).strftime("%Y-%m-%d")
        path = directory / f"device-logs-{day}.jsonl"
        with _file_lock:
            with path.open("a", encoding="utf-8") as handle:
                for row in rows:
                    payload = {
                        "id": row.id,
                        "device_id": row.device_id,
                        "device_label": row.device_label,
                        "tester_name": row.tester_name,
                        "session_id": row.session_id,
                        "app_version": row.app_version,
                        "android_version": row.android_version,
                        "client_log_id": row.client_log_id,
                        "level": row.level,
                        "tag": row.tag,
                        "message": row.message,
                        "metadata": row.metadata_json or {},
                        "occurred_at": _as_utc(row.occurred_at).isoformat()
                        if row.occurred_at
                        else None,
                        "received_at": _as_utc(row.received_at).isoformat()
                        if row.received_at
                        else None,
                    }
                    handle.write(json.dumps(payload, ensure_ascii=False, default=str) + "\n")
        _prune_old_files(directory, settings.device_log_retention_days)
        return path.name
    except OSError:
        return None


def _prune_old_files(directory: Path, retention_days: int) -> None:
    if retention_days <= 0:
        return
    cutoff = datetime.now(timezone.utc) - timedelta(days=retention_days)
    cutoff_ts = cutoff.timestamp()
    try:
        for path in directory.glob("device-logs-*.jsonl"):
            if path.is_file() and path.stat().st_mtime < cutoff_ts:
                path.unlink(missing_ok=True)
    except OSError:
        return


@router.post("/logs", response_model=DeviceLogIngestResponse)
def ingest_device_logs(
    payload: DeviceLogBatchInput,
    _: None = Depends(_verify_ingest_key),
    db: Session = Depends(get_db),
) -> DeviceLogIngestResponse:
    if not get_settings().device_log_ingest_enabled:
        return DeviceLogIngestResponse(accepted=0, duplicates=0, stored_file=None)
    ids = [entry.client_log_id for entry in payload.logs]
    existing = set(
        db.scalars(
            select(DeviceLog.client_log_id).where(
                DeviceLog.device_id == payload.device_id,
                DeviceLog.client_log_id.in_(ids),
            )
        ).all()
    )

    created: list[DeviceLog] = []
    seen: set[str] = set()
    duplicates = 0
    for entry in payload.logs:
        if entry.client_log_id in existing or entry.client_log_id in seen:
            duplicates += 1
            continue
        seen.add(entry.client_log_id)
        occurred_at = _as_utc(entry.occurred_at) or utcnow()
        row = DeviceLog(
            device_id=payload.device_id.strip()[:96],
            device_label=(payload.device_label or "").strip()[:120] or None,
            tester_name=(payload.tester_name or "").strip()[:80] or None,
            session_id=(payload.session_id or "").strip()[:64] or None,
            app_version=(payload.app_version or "").strip()[:32] or None,
            android_version=(payload.android_version or "").strip()[:64] or None,
            client_log_id=entry.client_log_id[:64],
            level=entry.level if entry.level in ALLOWED_LEVELS else "info",
            tag=entry.tag.strip()[:80] or "app",
            message=entry.message[:4000],
            metadata_json=_sanitize_metadata(entry.metadata),
            occurred_at=occurred_at,
            received_at=utcnow(),
        )
        db.add(row)
        created.append(row)

    db.commit()
    stored_file = _append_to_file(created)
    return DeviceLogIngestResponse(
        accepted=len(created),
        duplicates=duplicates,
        stored_file=stored_file,
    )


def _to_response(row: DeviceLog) -> DeviceLogResponse:
    return DeviceLogResponse(
        id=row.id,
        device_id=row.device_id,
        device_label=row.device_label,
        tester_name=row.tester_name,
        session_id=row.session_id,
        app_version=row.app_version,
        android_version=row.android_version,
        level=row.level,
        tag=row.tag,
        message=row.message,
        metadata=row.metadata_json or {},
        occurred_at=_as_utc(row.occurred_at) or utcnow(),
        received_at=_as_utc(row.received_at) or utcnow(),
    )


@router.get("/logs", response_model=DeviceLogListResponse)
def list_device_logs(
    after: Optional[datetime] = Query(default=None),
    limit: int = Query(default=200, ge=1, le=1000),
    device_id: Optional[str] = Query(default=None, max_length=96),
    tester: Optional[str] = Query(default=None, max_length=80),
    level: Optional[str] = Query(default=None),
    tag: Optional[str] = Query(default=None, max_length=80),
    _: User = Depends(require_roles("reviewer", "admin")),
    db: Session = Depends(get_db),
) -> DeviceLogListResponse:
    statement = select(DeviceLog)
    aware_after = _as_utc(after)
    if aware_after is not None:
        statement = statement.where(DeviceLog.received_at > aware_after)
    if device_id:
        statement = statement.where(DeviceLog.device_id == device_id)
    if tester:
        statement = statement.where(DeviceLog.tester_name == tester)
    if level:
        statement = statement.where(DeviceLog.level == level)
    if tag:
        statement = statement.where(DeviceLog.tag == tag)
    statement = statement.order_by(DeviceLog.received_at.desc()).limit(limit)
    rows = db.scalars(statement).all()
    return DeviceLogListResponse(
        logs=[_to_response(row) for row in rows],
        server_time=utcnow(),
    )


@router.delete("/logs")
def clear_device_logs(
    device_id: Optional[str] = Query(default=None, max_length=96),
    tester: Optional[str] = Query(default=None, max_length=80),
    _: User = Depends(require_roles("admin")),
    db: Session = Depends(get_db),
) -> dict[str, int]:
    statement = delete(DeviceLog)
    if device_id:
        statement = statement.where(DeviceLog.device_id == device_id)
    if tester:
        statement = statement.where(DeviceLog.tester_name == tester)
    result = db.execute(statement)
    db.commit()
    return {"deleted": int(result.rowcount or 0)}
