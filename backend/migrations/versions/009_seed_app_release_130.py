"""Seed the Guardian AI Android 1.3.0 release for App Control.

Revision ID: 009_seed_app_release_130
Revises: 008_seed_app_release
Create Date: 2026-12-15
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "009_seed_app_release_130"
down_revision = "008_seed_app_release"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.3.0.apk"
APK_SHA256 = "071c2bc4824101098a4369b191a7badffa3d281f73a752b09fc6e024c5062017"
APK_SIZE_BYTES = 51709081


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 6"
        )
    ).first()
    if existing is None:
        now = datetime.now(timezone.utc)
        bind.execute(
            sa.text(
                "INSERT INTO app_releases ("
                "id, platform, version_code, version_name, "
                "min_supported_version_code, apk_url, sha256, size_bytes, "
                "release_notes, is_active, published_by_user_id, "
                "published_at, created_at"
                ") VALUES ("
                ":id, 'android', 6, '1.3.0', 1, :apk_url, :sha256, :size_bytes, "
                ":release_notes, :is_active, NULL, :published_at, :created_at"
                ")"
            ),
            {
                "id": str(uuid4()),
                "apk_url": APK_URL,
                "sha256": APK_SHA256,
                "size_bytes": APK_SIZE_BYTES,
                "release_notes": (
                    "Adds an animated admin message inbox and a mandatory "
                    "force-update blocker."
                ),
                "is_active": True,
                "published_at": now,
                "created_at": now,
            },
        )

    bind.execute(
        sa.text(
            "UPDATE app_releases SET is_active = :inactive "
            "WHERE platform = 'android' AND version_code < 6 AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 6 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    bind.execute(
        sa.text(
            "UPDATE app_releases SET is_active = :active "
            "WHERE platform = 'android' AND version_code = 5"
        ),
        {"active": True},
    )
