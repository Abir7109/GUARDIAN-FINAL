"""Seed the Guardian AI Android 1.6.2 GD routing and location release.

Revision ID: 014_seed_app_release_162
Revises: 013_seed_app_release_161
Create Date: 2026-12-18
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "014_seed_app_release_162"
down_revision = "013_seed_app_release_161"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.2.apk"
APK_SHA256 = "e99379066c0fa59b1a53fe06d8cea33472b22e7888816ec3143bb4ba2627aaf8"
APK_SIZE_BYTES = 51725493


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 11"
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
                ":id, 'android', 11, '1.6.2', 11, :apk_url, :sha256, :size_bytes, "
                ":release_notes, :is_active, NULL, :published_at, :created_at"
                ")"
            ),
            {
                "id": str(uuid4()),
                "apk_url": APK_URL,
                "sha256": APK_SHA256,
                "size_bytes": APK_SIZE_BYTES,
                "release_notes": (
                    "Reliability update. Sends GD intake links to the SMS sender "
                    "who triggered Guardian, retargets reused incident links to "
                    "the current sender, and adds fresh-cache and last-known "
                    "location fallback for emergency alerts."
                ),
                "is_active": True,
                "published_at": now,
                "created_at": now,
            },
        )

    bind.execute(
        sa.text(
            "UPDATE app_releases SET is_active = :inactive "
            "WHERE platform = 'android' AND version_code <> 11 AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 11 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    latest = bind.execute(
        sa.text(
            "SELECT MAX(version_code) FROM app_releases "
            "WHERE platform = 'android' AND version_code < 11"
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
