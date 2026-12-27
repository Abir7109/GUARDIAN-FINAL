"""Seed the Guardian AI Android 1.6.5 release and queue its force-update push.

Revision ID: 018_seed_app_release_165
Revises: 017_app_release_update_push
Create Date: 2026-12-27
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "018_seed_app_release_165"
down_revision = "017_app_release_update_push"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.5.apk"
APK_SHA256 = "5e1ca7b16d50160b1b183c147f72b9598ea8ffe1163425963598f80840ccbf93"
APK_SIZE_BYTES = 51774677


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 14"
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
                ":id, 'android', 14, '1.6.5', 14, :apk_url, :sha256, :size_bytes, "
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
                    "Incident reporting and assistant update. Report a phone or "
                    "SIM incident directly from Home and track incident records, "
                    "with bilingual AI replies, action plans that follow your "
                    "language, optional IMEI on report forms, and push-announced "
                    "required updates."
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
            "WHERE platform = 'android' AND version_code <> 14 AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 14 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    latest = bind.execute(
        sa.text(
            "SELECT MAX(version_code) FROM app_releases "
            "WHERE platform = 'android' AND version_code < 14"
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
