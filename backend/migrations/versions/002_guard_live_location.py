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


def _existing_columns(table_name: str) -> set[str]:
    inspector = sa.inspect(op.get_bind())
    return {column["name"] for column in inspector.get_columns(table_name)}


def upgrade() -> None:
    # Migration 001 creates tables from the current metadata, so fresh databases
    # may already contain these columns. Only add what is actually missing.
    existing = _existing_columns("guard_devices")
    for column in GUARD_DEVICE_COLUMNS:
        if column.name not in existing:
            op.add_column("guard_devices", column)

    existing = _existing_columns("report_drafts")
    for column in REPORT_DRAFT_COLUMNS:
        if column.name not in existing:
            op.add_column("report_drafts", column)


def downgrade() -> None:
    existing = _existing_columns("report_drafts")
    for column in reversed(REPORT_DRAFT_COLUMNS):
        if column.name in existing:
            op.drop_column("report_drafts", column.name)

    existing = _existing_columns("guard_devices")
    for column in reversed(GUARD_DEVICE_COLUMNS):
        if column.name in existing:
            op.drop_column("guard_devices", column.name)
