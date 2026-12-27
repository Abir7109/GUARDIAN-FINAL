from __future__ import annotations

from datetime import datetime, timezone
from typing import Any, Optional

from sqlalchemy.orm import Session

from app.models.entities import AdminAlert, User


def record_admin_alert(
    db: Session,
    *,
    category: str,
    title: str,
    message: str = "",
    severity: str = "error",
    resource_type: Optional[str] = None,
    resource_id: Optional[str] = None,
    details: Optional[dict[str, Any]] = None,
    commit: bool = False,
) -> AdminAlert:
    """Persist an admin-visible failure notice. Never raises for bad input."""
    clean_severity = severity if severity in {"error", "warning", "info"} else "error"
    alert = AdminAlert(
        category=(category or "system")[:32],
        severity=clean_severity,
        title=(title or "Admin alert")[:160],
        message=(message or "")[:2000],
        resource_type=(resource_type or "")[:48] or None,
        resource_id=(resource_id or "")[:64] or None,
        details=dict(details or {}),
    )
    db.add(alert)
    if commit:
        db.commit()
        db.refresh(alert)
    return alert


def _iso(value: Optional[datetime]) -> Optional[str]:
    if value is None:
        return None
    if value.tzinfo is None:
        value = value.replace(tzinfo=timezone.utc)
    return value.isoformat()


def serialize_alert(alert: AdminAlert) -> dict[str, Any]:
    return {
        "id": alert.id,
        "category": alert.category,
        "severity": alert.severity,
        "title": alert.title,
        "message": alert.message,
        "resource_type": alert.resource_type,
        "resource_id": alert.resource_id,
        "details": alert.details or {},
        "created_at": _iso(alert.created_at),
        "read_at": _iso(alert.read_at),
        "read_by_user_id": alert.read_by_user_id,
        "is_read": alert.read_at is not None,
    }


def list_alerts(
    db: Session, *, limit: int = 50, unread_only: bool = False
) -> dict[str, Any]:
    query = db.query(AdminAlert)
    if unread_only:
        query = query.filter(AdminAlert.read_at.is_(None))
    rows = query.order_by(AdminAlert.created_at.desc()).limit(limit).all()
    unread = (
        db.query(AdminAlert).filter(AdminAlert.read_at.is_(None)).count()
    )
    return {
        "items": [serialize_alert(row) for row in rows],
        "unread": int(unread or 0),
    }


def mark_read(
    db: Session, alert_id: str, admin: User
) -> Optional[AdminAlert]:
    alert = db.get(AdminAlert, alert_id)
    if alert is None:
        return None
    if alert.read_at is None:
        alert.read_at = datetime.now(timezone.utc)
        alert.read_by_user_id = admin.id
        db.commit()
        db.refresh(alert)
    return alert


def mark_all_read(db: Session, admin: User) -> int:
    now = datetime.now(timezone.utc)
    count = (
        db.query(AdminAlert)
        .filter(AdminAlert.read_at.is_(None))
        .update(
            {AdminAlert.read_at: now, AdminAlert.read_by_user_id: admin.id},
            synchronize_session=False,
        )
    )
    db.commit()
    return int(count or 0)
