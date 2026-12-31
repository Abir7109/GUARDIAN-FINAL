"""Seed the Guardian AI Android 1.6.16 forced-shutdown alert and New Year gift release.

Revision ID: 032_seed_app_release_1616
Revises: 031_guard_presence_tracking
Create Date: 2026-12-31
"""
from __future__ import annotations

from datetime import datetime, timezone
from uuid import uuid4

import sqlalchemy as sa
from alembic import op

revision = "032_seed_app_release_1616"
down_revision = "031_guard_presence_tracking"
branch_labels = None
depends_on = None

APK_URL = "https://guardianlock.netlify.app/apk/guardian-ai-v1.6.16.apk"
APK_SHA256 = "e3c495c329be5369189641fc5b74f16dfa437e38971e8ebc71d0c1a18de1a36e"
APK_SIZE_BYTES = 51840637

RELEASE_NOTES = (
    "Guardian AI 1.6.16 — forced-shutdown alerts and a New Year 2027 surprise.\n\n"
    "- Forced power-off alerts: if the phone is switched off while Guard is on, "
    "Guard immediately sends the latest intruder photo and last known location "
    "to your consented emergency contacts by SMS and raises an admin alert.\n"
    "- Offline forced-off detection: the backend watches armed devices for lost "
    "Guard presence and still alerts contacts and admins when a phone dies "
    "without a shutdown broadcast.\n"
    "- Admin dashboard: forced-shutdown pop-ups now show the intruder photo, "
    "location, and time, and remain visible on the Guard live map for 30 minutes.\n"
    "- Happy New Year 2027: at 12:00 midnight a festive gift card pops up with "
    "a midnight notification. Tap the gift to unwrap it, collect a New Year "
    "blessing, and share the wish. The card stays available through New Year's Day.\n"
    "- Works while armed: Keep Guard switched on in the app for shutdown "
    "protection. With Guard switched off, shutdown behavior is unchanged.\n\n"
    "Platform note: The all-three-button hardware forced power-off remains a "
    "firmware-level limitation that Android apps cannot block, but it is now "
    "reported when detected."
)


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return

    existing = bind.execute(
        sa.text(
            "SELECT id FROM app_releases "
            "WHERE platform = 'android' AND version_code = 25"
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
                ":id, 'android', 25, '1.6.16', 25, :apk_url, :sha256, :size_bytes, "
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
            "WHERE platform = 'android' AND version_code <> 25 AND is_active = :active"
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
            "WHERE platform = 'android' AND version_code = 25 AND apk_url = :apk_url"
        ),
        {"apk_url": APK_URL},
    )
    latest = bind.execute(
        sa.text(
            "SELECT MAX(version_code) FROM app_releases "
            "WHERE platform = 'android' AND version_code < 25"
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
