"""Create admin_alerts table for the admin notification box.

Revision ID: 020_admin_alerts
Revises: 019_seed_app_release_166
Create Date: 2026-12-28
"""
from __future__ import annotations

import sqlalchemy as sa
from alembic import op

revision = "020_admin_alerts"
down_revision = "019_seed_app_release_166"
branch_labels = None
depends_on = None


def upgrade() -> None:
    bind = op.get_bind()
    if sa.inspect(bind).has_table("admin_alerts"):
        return
    op.create_table(
        "admin_alerts",
        sa.Column("id", sa.String(length=36), nullable=False),
        sa.Column("category", sa.String(length=32), nullable=False),
        sa.Column("severity", sa.String(length=16), nullable=False, server_default="error"),
        sa.Column("title", sa.String(length=160), nullable=False),
        sa.Column("message", sa.Text(), nullable=False, server_default=""),
        sa.Column("resource_type", sa.String(length=48), nullable=True),
        sa.Column("resource_id", sa.String(length=64), nullable=True),
        sa.Column("details", sa.JSON(), nullable=True),
        sa.Column("created_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("read_at", sa.DateTime(timezone=True), nullable=True),
        sa.Column("read_by_user_id", sa.String(length=36), nullable=True),
        sa.PrimaryKeyConstraint("id"),
    )
    op.create_index("ix_admin_alerts_category", "admin_alerts", ["category"])
    op.create_index("ix_admin_alerts_created_at", "admin_alerts", ["created_at"])


def downgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("admin_alerts"):
        return
    op.drop_index("ix_admin_alerts_created_at", table_name="admin_alerts")
    op.drop_index("ix_admin_alerts_category", table_name="admin_alerts")
    op.drop_table("admin_alerts")
