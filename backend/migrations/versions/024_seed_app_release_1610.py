"""Seed the Guardian AI Android 1.6.10 forced re-authentication release.

Revision ID: 024_seed_app_release_1610
Revises: 023_seed_app_release_169
Create Date: 2026-12-28
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "024_seed_app_release_1610"
down_revision = "023_seed_app_release_169"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.10.apk"
APK_SHA256 = "3933df29963ddeb312414a7f6e50dfd89296251589b8bf406c7a20d87da68c10"
APK_SIZE_BYTES = 51807637

RELEASE_NOTES = (
    "Required security update after the database migration. Every existing "
    "installation must update and sign in again. Old local sessions are cleared, "
    "offline mode is blocked until online re-authentication, and a clear "
    "English/Bangla notice explains the database migration. Create a new account "
    "if your old account is not available."
)


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 19"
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
                ":id, 'android', 19, '1.6.10', 19, :apk_url, :sha256, :size_bytes, "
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
            "WHERE platform = 'android' AND version_code <> 19 AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 19 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    latest = bind.execute(
        sa.text(
            "SELECT MAX(version_code) FROM app_releases "
            "WHERE platform = 'android' AND version_code < 19"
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
