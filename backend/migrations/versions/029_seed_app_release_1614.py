"""Seed the Guardian AI Android 1.6.14 armed-protection release.

Revision ID: 029_seed_app_release_1614
Revises: 028_seed_app_release_1613
Create Date: 2026-12-30
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "029_seed_app_release_1614"
down_revision = "028_seed_app_release_1613"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.14.apk"
APK_SHA256 = "523f482048a18d716e17850d72398cc2769a47bde30d9fa84ba3df0060e8fffd"
APK_SIZE_BYTES = 51824021

RELEASE_NOTES = (
    "Guardian AI 1.6.14 — smarter protection when every second counts: "
    "power-menu guard, shutdown alerts, SIM-swap defense, and USB data guard while armed.\n\n"
    "- Power-menu guard: While Guard is armed, the software power/global-actions "
    "menu is dismissed immediately and power-menu attempts are logged for the admin feed.\n"
    "- Shutdown visibility: An armed-device shutdown is recorded and reported, with "
    "critical severity if lockdown was active.\n"
    "- SIM-swap defense: Removing or swapping the SIM while armed is detected, logged, "
    "and triggers an immediate protection response — even inside a safe zone or cooldown.\n"
    "- USB data guard: On supported Device Owner devices, USB data signaling is blocked "
    "while armed. Any data-capable USB connection still detected triggers an alert, while "
    "normal charging stays untouched.\n"
    "- Clean disarm: USB and SIM protections return to normal behavior as soon as Guard "
    "is switched off.\n\n"
    "Platform note: USB blocking requires Device Owner provisioning and OEM support. "
    "The all-three-button hardware forced power-off remains a firmware-level limitation "
    "that Android apps cannot block."
)


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 23"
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
                ":id, 'android', 23, '1.6.14', 23, :apk_url, :sha256, :size_bytes, "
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
            "WHERE platform = 'android' AND version_code <> 23 AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 23 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    latest = bind.execute(
        sa.text(
            "SELECT MAX(version_code) FROM app_releases "
            "WHERE platform = 'android' AND version_code < 23"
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
