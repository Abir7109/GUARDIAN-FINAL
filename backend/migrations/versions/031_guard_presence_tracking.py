"""Add presence heartbeat field for dark-device (forced shutdown) detection.

Revision ID: 031_guard_presence_tracking
Revises: 030_seed_app_release_1615
Create Date: 2026-12-31
"""
from __future__ import annotations

import sqlalchemy as sa
from alembic import op

revision = "031_guard_presence_tracking"
down_revision = "030_seed_app_release_1615"
branch_labels = None
depends_on = None


def upgrade() -> None:
    bind = op.get_bind()
    inspector = sa.inspect(bind)
    if not inspector.has_table("guard_devices"):
        return
    columns = {column["name"] for column in inspector.get_columns("guard_devices")}
    if "last_presence_at" not in columns:
        op.add_column(
            "guard_devices",
            sa.Column("last_presence_at", sa.DateTime(timezone=True), nullable=True),
        )


def downgrade() -> None:
    bind = op.get_bind()
    inspector = sa.inspect(bind)
    if not inspector.has_table("guard_devices"):
        return
    columns = {column["name"] for column in inspector.get_columns("guard_devices")}
    if "last_presence_at" in columns:
        op.drop_column("guard_devices", "last_presence_at")
