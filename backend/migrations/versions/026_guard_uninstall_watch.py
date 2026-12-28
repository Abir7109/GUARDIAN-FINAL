"""Add uninstall-watch fields to guard_devices.

Revision ID: 026_guard_uninstall_watch
Revises: 025_seed_app_release_1611
Create Date: 2026-12-28
"""
from __future__ import annotations

import sqlalchemy as sa
from alembic import op

revision = "026_guard_uninstall_watch"
down_revision = "025_seed_app_release_1611"
branch_labels = None
depends_on = None


def upgrade() -> None:
    bind = op.get_bind()
    inspector = sa.inspect(bind)
    if not inspector.has_table("guard_devices"):
        return
    columns = {column["name"] for column in inspector.get_columns("guard_devices")}
    if "uninstall_suspected_at" not in columns:
        op.add_column(
            "guard_devices",
            sa.Column("uninstall_suspected_at", sa.DateTime(timezone=True), nullable=True),
        )
    if "uninstall_suspected_reason" not in columns:
        op.add_column(
            "guard_devices",
            sa.Column("uninstall_suspected_reason", sa.String(length=32), nullable=True),
        )


def downgrade() -> None:
    bind = op.get_bind()
    inspector = sa.inspect(bind)
    if not inspector.has_table("guard_devices"):
        return
    columns = {column["name"] for column in inspector.get_columns("guard_devices")}
    if "uninstall_suspected_reason" in columns:
        op.drop_column("guard_devices", "uninstall_suspected_reason")
    if "uninstall_suspected_at" in columns:
        op.drop_column("guard_devices", "uninstall_suspected_at")
