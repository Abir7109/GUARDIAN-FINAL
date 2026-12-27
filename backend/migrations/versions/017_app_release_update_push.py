"""Add update-push tracking columns to app_releases.

Revision ID: 017_app_release_update_push
Revises: 016_seed_app_release_164
Create Date: 2026-12-27
"""
from __future__ import annotations

import sqlalchemy as sa
from alembic import op

revision = "017_app_release_update_push"
down_revision = "016_seed_app_release_164"
branch_labels = None
depends_on = None


def _column_names(bind) -> set[str]:
    return {column["name"] for column in sa.inspect(bind).get_columns("app_releases")}


def upgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return
    columns = _column_names(bind)
    if "push_pending" not in columns:
        op.add_column(
            "app_releases",
            sa.Column(
                "push_pending",
                sa.Boolean(),
                nullable=False,
                server_default=sa.false(),
            ),
        )
    if "push_announced_at" not in columns:
        op.add_column(
            "app_releases",
            sa.Column("push_announced_at", sa.DateTime(timezone=True), nullable=True),
        )


def downgrade() -> None:
    bind = op.get_bind()
    if not sa.inspect(bind).has_table("app_releases"):
        return
    columns = _column_names(bind)
    for name in ("push_announced_at", "push_pending"):
        if name in columns:
            with op.batch_alter_table("app_releases") as batch_op:
                batch_op.drop_column(name)
