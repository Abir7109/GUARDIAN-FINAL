"""Add tester device diagnostics logs.

Revision ID: 004_device_diagnostics
Revises: 003_tenant_scoped_idempotency
Create Date: 2026-12-05
"""
from __future__ import annotations

import sqlalchemy as sa
from alembic import op

revision = "004_device_diagnostics"
down_revision = "003_tenant_scoped_idempotency"
branch_labels = None
depends_on = None


def upgrade() -> None:
    # Migration 001 uses Base.metadata.create_all(), so a brand-new database
    # already contains every table declared on the current models, including
    # device_logs. Only create what an older database is missing.
    bind = op.get_bind()
    inspector = sa.inspect(bind)
    if not inspector.has_table("device_logs"):
        op.create_table(
            "device_logs",
            sa.Column("id", sa.String(length=36), primary_key=True, nullable=False),
            sa.Column("device_id", sa.String(length=96), nullable=False),
            sa.Column("device_label", sa.String(length=120), nullable=True),
            sa.Column("tester_name", sa.String(length=80), nullable=True),
            sa.Column("session_id", sa.String(length=64), nullable=True),
            sa.Column("app_version", sa.String(length=32), nullable=True),
            sa.Column("android_version", sa.String(length=64), nullable=True),
            sa.Column("client_log_id", sa.String(length=64), nullable=False),
            sa.Column("level", sa.String(length=16), nullable=False),
            sa.Column("tag", sa.String(length=80), nullable=False),
            sa.Column("message", sa.Text(), nullable=False),
            sa.Column("metadata_json", sa.JSON(), nullable=True),
            sa.Column("occurred_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column("received_at", sa.DateTime(timezone=True), nullable=True),
        )
    existing_indexes = {
        index["name"] for index in inspector.get_indexes("device_logs")
    }
    indexes = (
        ("ix_device_logs_device_id", ["device_id"], False),
        ("ix_device_logs_tester_name", ["tester_name"], False),
        ("ix_device_logs_session_id", ["session_id"], False),
        ("ix_device_logs_level", ["level"], False),
        ("ix_device_logs_tag", ["tag"], False),
        ("ix_device_logs_occurred_at", ["occurred_at"], False),
        ("ix_device_logs_received_at", ["received_at"], False),
        ("ux_device_logs_device_client", ["device_id", "client_log_id"], True),
        ("ix_device_logs_received_level", ["received_at", "level"], False),
        ("ix_device_logs_tester_received", ["tester_name", "received_at"], False),
    )
    for name, columns, unique in indexes:
        if name not in existing_indexes:
            op.create_index(name, "device_logs", columns, unique=unique)


def downgrade() -> None:
    op.drop_table("device_logs")
