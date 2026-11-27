"""Add Guard live-location fields and case-file source metadata.

Revision ID: 002_guard_live_location
Revises: 001_initial_schema
Create Date: 2026-11-27
"""
from __future__ import annotations

import sqlalchemy as sa
from alembic import op

revision = "002_guard_live_location"
down_revision = "001_initial_schema"
branch_labels = None
depends_on = None

GUARD_DEVICE_COLUMNS = [
    sa.Column("last_latitude", sa.Float(), nullable=True),
    sa.Column("last_longitude", sa.Float(), nullable=True),
    sa.Column("last_location_accuracy", sa.Float(), nullable=True),
    sa.Column("last_location_at", sa.DateTime(timezone=True), nullable=True),
    sa.Column("last_location_source", sa.String(length=32), nullable=True),
    sa.Column("location_sharing", sa.Boolean(), nullable=False, server_default=sa.false()),
]

REPORT_DRAFT_COLUMNS = [
    sa.Column("source", sa.String(length=32), nullable=False, server_default="manual"),
]


def upgrade() -> None:
    for column in GUARD_DEVICE_COLUMNS:
        op.add_column("guard_devices", column)
    for column in REPORT_DRAFT_COLUMNS:
        op.add_column("report_drafts", column)


def downgrade() -> None:
    for column in reversed(REPORT_DRAFT_COLUMNS):
        op.drop_column("report_drafts", column.name)
    for column in reversed(GUARD_DEVICE_COLUMNS):
        op.drop_column("guard_devices", column.name)
