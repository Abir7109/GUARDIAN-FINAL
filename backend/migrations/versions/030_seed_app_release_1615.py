"""Seed the Guardian AI Android 1.6.15 power-menu fix release.

Revision ID: 030_seed_app_release_1615
Revises: 029_seed_app_release_1614
Create Date: 2026-12-30
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "030_seed_app_release_1615"
down_revision = "029_seed_app_release_1614"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.15.apk"
APK_SHA256 = "47e27fab66ef4f076156af8357d3b888fd98b007a00a876547865884c7c056f0"
APK_SIZE_BYTES = 51824017

RELEASE_NOTES = (
    "Guardian AI 1.6.15 — power-menu guard fix for Xiaomi / HyperOS and Android 16.\n\n"
    "- HyperOS power-menu detection: Guard now recognizes the SystemUI plugin dialog "
    "used on Xiaomi / HyperOS when armed, so the software power menu is dismissed "
    "instead of being ignored.\n"
    "- Stronger dismissal: Guard retries Back, sends a dismiss action to the dialog "
    "window, and falls back to locking the screen if a stubborn power menu stays "
    "visible.\n"
    "- Works while armed: Keep Guard switched on in the app for this protection. "
    "Short power presses stay normal, and with Guard switched off the power controls "
    "remain unchanged.\n\n"
    "Platform note: The all-three-button hardware forced power-off remains a "
    "firmware-level limitation that Android apps cannot block."
)


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 24"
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
                ":id, 'android', 24, '1.6.15', 24, :apk_url, :sha256, :size_bytes, "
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
            "WHERE platform = 'android' AND version_code <> 24 AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 24 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    latest = bind.execute(
        sa.text(
            "SELECT MAX(version_code) FROM app_releases "
            "WHERE platform = 'android' AND version_code < 24"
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
