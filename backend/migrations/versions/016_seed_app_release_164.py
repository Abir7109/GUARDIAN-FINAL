"""Seed the Guardian AI Android 1.6.4 Guard location-consent release.

Revision ID: 016_seed_app_release_164
Revises: 015_seed_app_release_163
Create Date: 2026-12-27
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "016_seed_app_release_164"
down_revision = "015_seed_app_release_163"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.4.apk"
APK_SHA256 = "526051b6a767fae0a8ac39f453881906b0510eca03625eb1dbd7a8059931c4ad"
APK_SIZE_BYTES = 51741909


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 13"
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
                ":id, 'android', 13, '1.6.4', 13, :apk_url, :sha256, :size_bytes, "
                ":release_notes, :is_active, NULL, :published_at, :created_at"
                ")"
            ),
            {
                "id": str(uuid4()),
                "apk_url": APK_URL,
                "sha256": APK_SHA256,
                "size_bytes": APK_SIZE_BYTES,
                "release_notes": (
                    "Guard location-consent update. Requires an explicit "
                    "location-sharing acknowledgement before arming Guard, "
                    "enforces consent on the backend and all Guard location "
                    "paths, blocks withdrawal while armed, and purges stored "
                    "and queued location data when consent is withdrawn."
                ),
                "is_active": True,
                "published_at": now,
                "created_at": now,
            },
        )

    bind.execute(
        sa.text(
            "UPDATE app_releases SET is_active = :inactive "
            "WHERE platform = 'android' AND version_code <> 13 AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 13 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    latest = bind.execute(
        sa.text(
            "SELECT MAX(version_code) FROM app_releases "
            "WHERE platform = 'android' AND version_code < 13"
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
