"""Seed the Guardian AI Android 1.6.12 power-shield and SMS-safety release.

Revision ID: 027_seed_app_release_1612
Revises: 026_guard_uninstall_watch
Create Date: 2026-12-29
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "027_seed_app_release_1612"
down_revision = "026_guard_uninstall_watch"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.12.apk"
APK_SHA256 = "170ef96337144ab580f49ecd52fd45fcaea3b2a01c1bf0d61bc83df44a42ad05"
APK_SIZE_BYTES = 51807637

RELEASE_NOTES = (
    "Required security hotfix. Hardens fake-shutdown and power-menu detection, "
    "restores active alarm and lockdown protection after reboot, and reports "
    "power-shield bypasses to the admin feed. Chat-triggered emergencies no "
    "longer send SMS to the triggering number, while SMS-origin alerts keep "
    "trusted-contact fallback controls."
)


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 21"
        )
    ).first()
    if existing is None:
        now = datetime.now(timezone.utc)
        bind.execute(
            sa.text(
                "INSERT INTO app_releases ("
                "id, platform, version_code, version_name, "
                "min_supported_version_code, apk_url, sha256, size_bytes, "
                "release_notes, is_active, push_pending, push_announced_at, "
                "published_by_user_id, published_at, created_at"
                ") VALUES ("
                ":id, 'android', 21, '1.6.12', 21, :apk_url, :sha256, :size_bytes, "
                ":release_notes, :is_active, :push_pending, NULL, "
                "NULL, :published_at, :created_at"
                ")"
            ),
            {
                "id": str(uuid4()),
                "apk_url": APK_URL,
                "sha256": APK_SHA256,
                "size_bytes": APK_SIZE_BYTES,
                "release_notes": RELEASE_NOTES,
                "is_active": True,
                "push_pending": True,
                "published_at": now,
                "created_at": now,
            },
        )

    bind.execute(
        sa.text(
            "UPDATE app_releases SET is_active = :inactive, push_pending = :inactive "
            "WHERE platform = 'android' AND version_code <> 21 AND is_active = :active"
        ),
        {"inactive": False, "active": True},
    )


def downgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return
    bind.execute(
        sa.text(
            "DELETE FROM app_releases "
            "WHERE platform = 'android' AND version_code = 21 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    latest = bind.execute(
        sa.text(
            "SELECT MAX(version_code) FROM app_releases "
            "WHERE platform = 'android' AND version_code < 21"
        )
    ).scalar()
    if latest is not None:
        bind.execute(
            sa.text(
                "UPDATE app_releases SET is_active = :active, push_pending = :pending "
                "WHERE platform = 'android' AND version_code = :version_code"
            ),
            {"active": True, "pending": True, "version_code": latest},
        )
