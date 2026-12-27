"""Seed the Guardian AI Android 1.6.6 release and queue its force-update push.

Revision ID: 019_seed_app_release_166
Revises: 018_seed_app_release_165
Create Date: 2026-12-28
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "019_seed_app_release_166"
down_revision = "018_seed_app_release_165"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.6.apk"
APK_SHA256 = "37396c09f4704e0fee8f21ad038cc729418be4486d7644f217ce7c26f3dc5485"
APK_SIZE_BYTES = 51774673


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 15"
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
                ":id, 'android', 15, '1.6.6', 15, :apk_url, :sha256, :size_bytes, "
                ":release_notes, :is_active, :push_pending, NULL, "
                "NULL, :published_at, :created_at"
                ")"
            ),
            {
                "id": str(uuid4()),
                "apk_url": APK_URL,
                "sha256": APK_SHA256,
                "size_bytes": APK_SIZE_BYTES,
                "release_notes": (
                    "Emergency contact SMS alerts: admin lockdowns text every "
                    "consented emergency contact immediately, contacts are notified "
                    "when added or updated, and additional trusted contacts sync."
                ),
                "is_active": True,
                "push_pending": True,
                "published_at": now,
                "created_at": now,
            },
        )

    bind.execute(
        sa.text(
            "UPDATE app_releases SET is_active = :inactive, push_pending = :inactive "
            "WHERE platform = 'android' AND version_code <> 15 AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 15 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    latest = bind.execute(
        sa.text(
            "SELECT MAX(version_code) FROM app_releases "
            "WHERE platform = 'android' AND version_code < 15"
        )
    ).scalar()
    if latest is not None:
        bind.execute(
            sa.text(
                "UPDATE app_releases SET is_active = :active "
                "WHERE platform = 'android' AND version_code = :version_code"
            ),
            {"active": True, "version_code": latest},
        )
