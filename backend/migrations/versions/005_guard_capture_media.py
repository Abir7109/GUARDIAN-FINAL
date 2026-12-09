"""Add guard trigger-time capture sessions and media.

Revision ID: 005_guard_capture_media
Revises: 004_device_diagnostics
Create Date: 2026-12-09
"""
from __future__ import annotations

import sqlalchemy as sa
from alembic import op

revision = "005_guard_capture_media"
down_revision = "004_device_diagnostics"
branch_labels = None
depends_on = None


def _create_indexes(table: str, indexes: tuple[tuple[str, list[str], bool], ...]) -> None:
    inspector = sa.inspect(op.get_bind())
    existing = {index["name"] for index in inspector.get_indexes(table)}
    for name, columns, unique in indexes:
        if name not in existing:
            op.create_index(name, table, columns, unique=unique)


def upgrade() -> None:
    # Migration 001 uses Base.metadata.create_all(), so a brand-new database
    # already contains these tables. Only create what an older database lacks.
    inspector = sa.inspect(op.get_bind())
    if not inspector.has_table("guard_capture_sessions"):
        op.create_table(
            "guard_capture_sessions",
            sa.Column("id", sa.String(length=36), primary_key=True, nullable=False),
            sa.Column("user_id", sa.String(length=36), nullable=False),
            sa.Column("device_id", sa.String(length=36), nullable=True),
            sa.Column("incident_id", sa.String(length=36), nullable=True),
            sa.Column("view_token", sa.String(length=64), nullable=False),
            sa.Column("expires_at", sa.DateTime(timezone=True), nullable=False),
            sa.Column("created_at", sa.DateTime(timezone=True), nullable=True),
            sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
            sa.ForeignKeyConstraint(["device_id"], ["guard_devices.id"], ondelete="SET NULL"),
            sa.ForeignKeyConstraint(["incident_id"], ["incidents.id"], ondelete="SET NULL"),
        )
    _create_indexes(
        "guard_capture_sessions",
        (
            ("ix_guard_capture_sessions_user_id", ["user_id"], False),
            ("ix_guard_capture_sessions_device_id", ["device_id"], False),
            ("ix_guard_capture_sessions_incident_id", ["incident_id"], False),
            ("ix_guard_capture_sessions_view_token", ["view_token"], True),
        ),
    )

    inspector = sa.inspect(op.get_bind())
    if not inspector.has_table("guard_capture_media"):
        op.create_table(
            "guard_capture_media",
            sa.Column("id", sa.String(length=36), primary_key=True, nullable=False),
            sa.Column("session_id", sa.String(length=36), nullable=False),
            sa.Column("camera", sa.String(length=16), nullable=False),
            sa.Column("mime_type", sa.String(length=64), nullable=True),
            sa.Column("size_bytes", sa.Integer(), nullable=False),
            sa.Column("sha256", sa.String(length=64), nullable=False),
            sa.Column("captured_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column("created_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column("data", sa.LargeBinary(), nullable=False),
            sa.ForeignKeyConstraint(
                ["session_id"], ["guard_capture_sessions.id"], ondelete="CASCADE"
            ),
        )
    _create_indexes(
        "guard_capture_media",
        (("ix_guard_capture_media_session_id", ["session_id"], False),),
    )


def downgrade() -> None:
    op.drop_table("guard_capture_media")
    op.drop_table("guard_capture_sessions")
