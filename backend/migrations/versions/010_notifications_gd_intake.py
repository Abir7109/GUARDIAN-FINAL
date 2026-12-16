"""Add notification revocation and GD intake workflow tables.

Revision ID: 010_notifications_gd_intake
Revises: 009_seed_app_release_130
Create Date: 2026-12-15
"""
from __future__ import annotations

import sqlalchemy as sa
from alembic import op

from app.models.entities import (
    GdIntakeAttachment,
    GdIntakeLink,
    GdIntakeMessage,
    GdIntakeSubmission,
)

revision = "010_notifications_gd_intake"
down_revision = "009_seed_app_release_130"
branch_labels = None
depends_on = None


def _add_columns(table: str, columns: tuple[sa.Column, ...]) -> None:
    inspector = sa.inspect(op.get_bind())
    if not inspector.has_table(table):
        return
    existing = {column["name"] for column in inspector.get_columns(table)}
    for column in columns:
        if column.name not in existing:
            op.add_column(table, column)


def _create_indexes(table: str, indexes: tuple[tuple[str, list[str], bool], ...]) -> None:
    inspector = sa.inspect(op.get_bind())
    if not inspector.has_table(table):
        return
    existing = {index["name"] for index in inspector.get_indexes(table)}
    for name, columns, unique in indexes:
        if name not in existing:
            op.create_index(name, table, columns, unique=unique)


def upgrade() -> None:
    bind = op.get_bind()

    _add_columns(
        "notifications",
        (
            sa.Column("batch_id", sa.String(length=36), nullable=True),
            sa.Column("revoked_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column("revoked_by_user_id", sa.String(length=36), nullable=True),
            sa.Column("deleted_by_user_at", sa.DateTime(timezone=True), nullable=True),
        ),
    )
    _create_indexes(
        "notifications",
        (("ix_notifications_batch_id", ["batch_id"], False),),
    )
    if sa.inspect(bind).has_table("notifications"):
        bind.execute(
            sa.text(
                "UPDATE notifications SET batch_id = id "
                "WHERE batch_id IS NULL"
            )
        )

    _add_columns(
        "incidents",
        (
            sa.Column("trigger_channel", sa.String(length=32), nullable=True),
            sa.Column("trigger_sender_encrypted", sa.Text(), nullable=True),
            sa.Column("trigger_sender_masked", sa.String(length=120), nullable=True),
            sa.Column("trigger_sender_phone_encrypted", sa.Text(), nullable=True),
            sa.Column("trigger_package", sa.String(length=120), nullable=True),
        ),
    )

    GdIntakeLink.__table__.create(bind=bind, checkfirst=True)
    GdIntakeSubmission.__table__.create(bind=bind, checkfirst=True)
    GdIntakeAttachment.__table__.create(bind=bind, checkfirst=True)
    GdIntakeMessage.__table__.create(bind=bind, checkfirst=True)
    _create_indexes(
        "gd_intake_links",
        (
            ("ix_gd_intake_links_incident_id", ["incident_id"], False),
            ("ix_gd_intake_links_user_id", ["user_id"], False),
            ("ix_gd_intake_links_report_draft_id", ["report_draft_id"], False),
            ("ix_gd_intake_links_token_hash", ["token_hash"], True),
            ("ix_gd_intake_links_status", ["status"], False),
        ),
    )
    _create_indexes(
        "gd_intake_submissions",
        (
            ("ix_gd_intake_submissions_link_id", ["link_id"], True),
            ("ix_gd_intake_submissions_incident_id", ["incident_id"], False),
            ("ix_gd_intake_submissions_final_report_draft_id", ["final_report_draft_id"], False),
            ("ix_gd_intake_submissions_final_token_hash", ["final_token_hash"], True),
            ("ix_gd_intake_submissions_status", ["status"], False),
        ),
    )
    _create_indexes(
        "gd_intake_attachments",
        (
            ("ix_gd_intake_attachments_submission_id", ["submission_id"], False),
            ("ix_gd_intake_attachments_incident_id", ["incident_id"], False),
        ),
    )
    _create_indexes(
        "gd_intake_messages",
        (
            ("ix_gd_intake_messages_link_id", ["link_id"], False),
            ("ix_gd_intake_messages_submission_id", ["submission_id"], False),
        ),
    )


def downgrade() -> None:
    inspector = sa.inspect(op.get_bind())
    for table in (
        "gd_intake_messages",
        "gd_intake_attachments",
        "gd_intake_submissions",
        "gd_intake_links",
    ):
        if inspector.has_table(table):
            op.drop_table(table)

    for table, columns in (
        (
            "incidents",
            (
                "trigger_package",
                "trigger_sender_phone_encrypted",
                "trigger_sender_masked",
                "trigger_sender_encrypted",
                "trigger_channel",
            ),
        ),
        (
            "notifications",
            (
                "deleted_by_user_at",
                "revoked_by_user_id",
                "revoked_at",
                "batch_id",
            ),
        ),
    ):
        if not inspector.has_table(table):
            continue
        existing = {column["name"] for column in inspector.get_columns(table)}
        with op.batch_alter_table(table) as batch:
            for column in columns:
                if column in existing:
                    batch.drop_column(column)
