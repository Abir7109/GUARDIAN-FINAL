"""Seed the Guardian AI Android 1.6.0 reliability release.

Revision ID: 012_seed_app_release_160
Revises: 011_seed_app_release_150
Create Date: 2026-12-17
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "012_seed_app_release_160"
down_revision = "011_seed_app_release_150"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.0.apk"
APK_SHA256 = "c3e18a60e0320be71327d90c873842085e8ee4bc1c24714656f3a2e387b2ae02"
APK_SIZE_BYTES = 51725469


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 9"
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
                ":id, 'android', 9, '1.6.0', 8, :apk_url, :sha256, :size_bytes, "
                ":release_notes, :is_active, NULL, :published_at, :created_at"
                ")"
            ),
            {
                "id": str(uuid4()),
                "apk_url": APK_URL,
                "sha256": APK_SHA256,
                "size_bytes": APK_SIZE_BYTES,
                "release_notes": (
                    "Reliability update. Auto-restores Guard protection when the "
                    "app process starts after an update or reboot, including on "
                    "MIUI devices that block package-replaced broadcasts. "
                    "Version 1.5.0 remains supported."
                ),
                "is_active": True,
                "published_at": now,
                "created_at": now,
            },
        )

    bind.execute(
        sa.text(
            "UPDATE app_releases SET is_active = :inactive "
            "WHERE platform = 'android' AND version_code <> 9 AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 9 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    latest = bind.execute(
        sa.text(
            "SELECT MAX(version_code) FROM app_releases "
            "WHERE platform = 'android' AND version_code < 9"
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
