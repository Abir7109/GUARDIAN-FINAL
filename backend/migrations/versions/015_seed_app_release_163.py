"""Seed the Guardian AI Android 1.6.3 reliability release.

Revision ID: 015_seed_app_release_163
Revises: 014_seed_app_release_162
Create Date: 2026-12-26
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "015_seed_app_release_163"
down_revision = "014_seed_app_release_162"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.3.apk"
APK_SHA256 = "e434a5b71756997dacdd38bc288143576b55600389dd77630db28e2842c562ce"
APK_SIZE_BYTES = 51741909


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 12"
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
                ":id, 'android', 12, '1.6.3', 12, :apk_url, :sha256, :size_bytes, "
                ":release_notes, :is_active, NULL, :published_at, :created_at"
                ")"
            ),
            {
                "id": str(uuid4()),
                "apk_url": APK_URL,
                "sha256": APK_SHA256,
                "size_bytes": APK_SIZE_BYTES,
                "release_notes": (
                    "Reliability update. Prevents out-of-order Guardian Defense "
                    "intake and media retries from reopening handled cases, isolates "
                    "remote siren stops from lockdown release, and restores Guard "
                    "protection after OEM idle kills."
                ),
                "is_active": True,
                "published_at": now,
                "created_at": now,
            },
        )

    bind.execute(
        sa.text(
            "UPDATE app_releases SET is_active = :inactive "
            "WHERE platform = 'android' AND version_code <> 12 AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 12 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    latest = bind.execute(
        sa.text(
            "SELECT MAX(version_code) FROM app_releases "
            "WHERE platform = 'android' AND version_code < 12"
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
