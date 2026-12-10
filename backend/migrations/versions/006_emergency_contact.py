"""Add trusted emergency contacts and escalation alert state.

Revision ID: 006_emergency_contact
Revises: 005_guard_capture_media
Create Date: 2026-12-10
"""
from __future__ import annotations

import sqlalchemy as sa
from alembic import op

from app.models.entities import AutopilotActivity, AutopilotConfig

revision = "006_emergency_contact"
down_revision = "005_guard_capture_media"
branch_labels = None
depends_on = None


def _create_indexes(table: str, indexes: tuple[tuple[str, list[str], bool], ...]) -> None:
    inspector = sa.inspect(op.get_bind())
    if not inspector.has_table(table):
        return
    existing = {index["name"] for index in inspector.get_indexes(table)}
    for name, columns, unique in indexes:
        if name not in existing:
            op.create_index(name, table, columns, unique=unique)


def _add_columns(table: str, columns: tuple[sa.Column, ...]) -> None:
    inspector = sa.inspect(op.get_bind())
    if not inspector.has_table(table):
        return
    existing = {column["name"] for column in inspector.get_columns(table)}
    for column in columns:
        if column.name not in existing:
            op.add_column(table, column)


def upgrade() -> None:
    bind = op.get_bind()
    AutopilotConfig.__table__.create(bind=bind, checkfirst=True)
    AutopilotActivity.__table__.create(bind=bind, checkfirst=True)

    # A fresh database created by migration 001 may already contain these
    # columns/table through Base.metadata.create_all(). Only add what is missing.
    _add_columns(
        "trusted_contacts",
        (
            sa.Column("client_contact_id", sa.String(length=64), nullable=True),
            sa.Column(
                "is_primary_emergency",
                sa.Boolean(),
                nullable=False,
                server_default=sa.false(),
            ),
            sa.Column(
                "emergency_consent",
                sa.Boolean(),
                nullable=False,
                server_default=sa.false(),
            ),
            sa.Column(
                "preferred_language",
                sa.String(length=8),
                nullable=False,
                server_default=sa.text("'en'"),
            ),
        ),
    )
    _create_indexes(
        "trusted_contacts",
        (
            ("ix_trusted_contacts_client_contact_id", ["client_contact_id"], False),
            ("ix_trusted_contacts_is_primary_emergency", ["is_primary_emergency"], False),
            (
                "ux_trusted_contacts_user_client_contact",
                ["user_id", "client_contact_id"],
                True,
            ),
        ),
    )

    _add_columns(
        "autopilot_config",
        (
            sa.Column(
                "auto_emergency_contact",
                sa.Boolean(),
                nullable=False,
                server_default=sa.false(),
            ),
        ),
    )

    inspector = sa.inspect(op.get_bind())
    if not inspector.has_table("emergency_contact_alerts"):
        op.create_table(
            "emergency_contact_alerts",
            sa.Column("id", sa.String(length=36), primary_key=True, nullable=False),
            sa.Column("incident_id", sa.String(length=36), nullable=False),
            sa.Column("contact_id", sa.String(length=36), nullable=False),
            sa.Column("user_id", sa.String(length=36), nullable=False),
            sa.Column("report_draft_id", sa.String(length=36), nullable=True),
            sa.Column(
                "status",
                sa.String(length=32),
                nullable=False,
                server_default=sa.text("'pending'"),
            ),
            sa.Column(
                "provider",
                sa.String(length=24),
                nullable=False,
                server_default=sa.text("'mock'"),
            ),
            sa.Column("voice_call_sid", sa.String(length=64), nullable=True),
            sa.Column("sms_message_sid", sa.String(length=64), nullable=True),
            sa.Column("to_masked", sa.String(length=32), nullable=True),
            sa.Column("link_token_hash", sa.String(length=64), nullable=True),
            sa.Column("link_expires_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column(
                "download_count",
                sa.Integer(),
                nullable=False,
                server_default=sa.text("0"),
            ),
            sa.Column("last_downloaded_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column("error_code", sa.String(length=64), nullable=True),
            sa.Column("error_detail", sa.Text(), nullable=True),
            sa.Column(
                "triggered_by_role",
                sa.String(length=24),
                nullable=False,
                server_default=sa.text("'autopilot'"),
            ),
            sa.Column("created_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column("updated_at", sa.DateTime(timezone=True), nullable=True),
            sa.ForeignKeyConstraint(["incident_id"], ["incidents.id"], ondelete="CASCADE"),
            sa.ForeignKeyConstraint(
                ["contact_id"], ["trusted_contacts.id"], ondelete="CASCADE"
            ),
            sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
            sa.ForeignKeyConstraint(
                ["report_draft_id"], ["report_drafts.id"], ondelete="SET NULL"
            ),
        )
    _create_indexes(
        "emergency_contact_alerts",
        (
            ("ix_emergency_contact_alerts_incident_id", ["incident_id"], False),
            ("ix_emergency_contact_alerts_contact_id", ["contact_id"], False),
            ("ix_emergency_contact_alerts_user_id", ["user_id"], False),
            (
                "ix_emergency_contact_alerts_report_draft_id",
                ["report_draft_id"],
                False,
            ),
            ("ix_emergency_contact_alerts_status", ["status"], False),
            (
                "ix_emergency_contact_alerts_link_token_hash",
                ["link_token_hash"],
                True,
            ),
            (
                "ux_emergency_contact_alerts_incident_contact",
                ["incident_id", "contact_id"],
                True,
            ),
        ),
    )


def downgrade() -> None:
    inspector = sa.inspect(op.get_bind())
    if inspector.has_table("emergency_contact_alerts"):
        op.drop_table("emergency_contact_alerts")
    if inspector.has_table("autopilot_config"):
        autopilot_columns = {
            column["name"] for column in inspector.get_columns("autopilot_config")
        }
        if "auto_emergency_contact" in autopilot_columns:
            with op.batch_alter_table("autopilot_config") as batch:
                batch.drop_column("auto_emergency_contact")
    if not inspector.has_table("trusted_contacts"):
        return
    existing_indexes = {
        index["name"] for index in inspector.get_indexes("trusted_contacts")
    }
    for index_name in (
        "ix_trusted_contacts_client_contact_id",
        "ix_trusted_contacts_is_primary_emergency",
        "ux_trusted_contacts_user_client_contact",
    ):
        if index_name in existing_indexes:
            op.drop_index(index_name, table_name="trusted_contacts")
    with op.batch_alter_table("trusted_contacts") as batch:
        batch.drop_column("preferred_language")
        batch.drop_column("emergency_consent")
        batch.drop_column("is_primary_emergency")
        batch.drop_column("client_contact_id")
