"""Seed the Guardian AI Android 1.6.13 hardware-key shield release.

Revision ID: 028_seed_app_release_1613
Revises: 027_seed_app_release_1612
Create Date: 2026-12-29
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "028_seed_app_release_1613"
down_revision = "027_seed_app_release_1612"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.13.apk"
APK_SHA256 = "48f5d522b13f8531ef69f204a604c1b1cb5563c18343e5f2ed77ce7ac8d67d6c"
APK_SIZE_BYTES = 51807637

RELEASE_NOTES = (
    "Required security hardening. Detects and diverts delivered power/volume "
    "hardware key chords during alerts, restores active lockdown first after "
    "reboot, records whether a shutdown broadcast preceded the bypass, and "
    "supports device-owner lock-task blocking of the software power and "
    "global-actions menu. The all-three-button hardware forced power-off is a "
    "firmware/PMIC limit that apps cannot prevent."
)


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 22"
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
                ":id, 'android', 22, '1.6.13', 22, :apk_url, :sha256, :size_bytes, "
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
            "WHERE platform = 'android' AND version_code <> 22 AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 22 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    latest = bind.execute(
        sa.text(
            "SELECT MAX(version_code) FROM app_releases "
            "WHERE platform = 'android' AND version_code < 22"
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
