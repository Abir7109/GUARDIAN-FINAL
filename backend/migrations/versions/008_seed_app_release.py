"""Seed the Guardian AI Android 1.2.2 release for App Control.

Revision ID: 008_seed_app_release
Revises: 007_app_control
Create Date: 2026-12-15
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "008_seed_app_release"
down_revision = "007_app_control"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.2.2.apk"
APK_SHA256 = "76edf9856ef2c858e9d0d38f325538bd4aea70ded4b2f668075b9b288a2bc372"
APK_SIZE_BYTES = 51650453


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 5"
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
                ":id, 'android', 5, '1.2.2', 1, :apk_url, :sha256, :size_bytes, "
                ":release_notes, :is_active, NULL, :published_at, :created_at"
                ")"
            ),
            {
                "id": str(uuid4()),
                "apk_url": APK_URL,
                "sha256": APK_SHA256,
                "size_bytes": APK_SIZE_BYTES,
                "release_notes": (
                    "Fixes duplicate admin notifications and refreshes App Control."
                ),
                "is_active": True,
                "published_at": now,
                "created_at": now,
            },
        )

    bind.execute(
        sa.text(
            "UPDATE app_releases SET is_active = :inactive "
            "WHERE platform = 'android' AND version_code = 2 "
            "AND version_name = 'github' AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 5 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
