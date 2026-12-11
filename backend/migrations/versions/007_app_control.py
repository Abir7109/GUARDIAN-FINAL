"""Admin app control: releases, remote config, activity analytics, push, blocking.

Revision ID: 007_app_control
Revises: 006_emergency_contact
Create Date: 2026-12-11
"""
from __future__ import annotations

import sqlalchemy as sa
from alembic import op

revision = "007_app_control"
down_revision = "006_emergency_contact"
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
    inspector = sa.inspect(op.get_bind())

    if not inspector.has_table("app_releases"):
        op.create_table(
            "app_releases",
            sa.Column("id", sa.String(length=36), primary_key=True, nullable=False),
            sa.Column(
                "platform",
                sa.String(length=16),
                nullable=False,
                server_default=sa.text("'android'"),
            ),
            sa.Column("version_code", sa.Integer(), nullable=False),
            sa.Column("version_name", sa.String(length=32), nullable=False),
            sa.Column(
                "min_supported_version_code",
                sa.Integer(),
                nullable=False,
                server_default=sa.text("1"),
            ),
            sa.Column("apk_url", sa.String(length=1024), nullable=False),
            sa.Column("sha256", sa.String(length=64), nullable=True),
            sa.Column("size_bytes", sa.Integer(), nullable=True),
            sa.Column("release_notes", sa.Text(), nullable=True, server_default=sa.text("''")),
            sa.Column(
                "is_active",
                sa.Boolean(),
                nullable=False,
                server_default=sa.true(),
            ),
            sa.Column("published_by_user_id", sa.String(length=36), nullable=True),
            sa.Column("published_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column("created_at", sa.DateTime(timezone=True), nullable=True),
        )
    _create_indexes(
        "app_releases",
        (
            ("ix_app_releases_is_active", ["is_active"], False),
            ("ux_app_releases_platform_version", ["platform", "version_code"], True),
        ),
    )

    if not inspector.has_table("app_config"):
        op.create_table(
            "app_config",
            sa.Column("key", sa.String(length=80), primary_key=True, nullable=False),
            sa.Column("value_json", sa.JSON(), nullable=True),
            sa.Column("updated_by_user_id", sa.String(length=36), nullable=True),
            sa.Column("updated_at", sa.DateTime(timezone=True), nullable=True),
        )

    if not inspector.has_table("app_activity_events"):
        op.create_table(
            "app_activity_events",
            sa.Column("id", sa.String(length=36), primary_key=True, nullable=False),
            sa.Column("user_id", sa.String(length=36), nullable=False),
            sa.Column("device_fingerprint", sa.String(length=96), nullable=True),
            sa.Column("event_type", sa.String(length=48), nullable=False),
            sa.Column("screen", sa.String(length=80), nullable=True),
            sa.Column("duration_seconds", sa.Integer(), nullable=True),
            sa.Column("metadata_json", sa.JSON(), nullable=True),
            sa.Column("client_event_id", sa.String(length=64), nullable=False),
            sa.Column("occurred_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column("created_at", sa.DateTime(timezone=True), nullable=True),
            sa.ForeignKeyConstraint(["user_id"], ["users.id"], ondelete="CASCADE"),
        )
    _create_indexes(
        "app_activity_events",
        (
            ("ix_app_activity_events_user_id", ["user_id"], False),
            ("ix_app_activity_events_device_fingerprint", ["device_fingerprint"], False),
            ("ix_app_activity_events_event_type", ["event_type"], False),
            ("ix_app_activity_events_occurred_at", ["occurred_at"], False),
            ("ix_app_activity_user_occurred", ["user_id", "occurred_at"], False),
            ("ix_app_activity_type_occurred", ["event_type", "occurred_at"], False),
            ("ux_app_activity_user_client_event", ["user_id", "client_event_id"], True),
        ),
    )

    _add_columns(
        "users",
        (
            sa.Column("blocked_at", sa.DateTime(timezone=True), nullable=True),
            sa.Column("blocked_reason", sa.String(length=500), nullable=True),
            sa.Column("blocked_by_user_id", sa.String(length=36), nullable=True),
        ),
    )

    _add_columns(
        "guard_devices",
        (
            sa.Column("fcm_token", sa.String(length=512), nullable=True),
            sa.Column("push_token_updated_at", sa.DateTime(timezone=True), nullable=True),
        ),
    )
    _create_indexes(
        "guard_devices",
        (("ix_guard_devices_fcm_token", ["fcm_token"], False),),
    )

    _add_columns(
        "notifications",
        (
            sa.Column(
                "kind",
                sa.String(length=32),
                nullable=False,
                server_default=sa.text("'admin'"),
            ),
            sa.Column("data_json", sa.JSON(), nullable=True),
            sa.Column("target_device_id", sa.String(length=36), nullable=True),
            sa.Column("sent_at", sa.DateTime(timezone=True), nullable=True),
        ),
    )
    _create_indexes(
        "notifications",
        (
            ("ix_notifications_kind", ["kind"], False),
            ("ix_notifications_target_device_id", ["target_device_id"], False),
        ),
    )


def downgrade() -> None:
    inspector = sa.inspect(op.get_bind())

    if inspector.has_table("notifications"):
        existing_indexes = {
            index["name"] for index in inspector.get_indexes("notifications")
        }
        for name in ("ix_notifications_kind", "ix_notifications_target_device_id"):
            if name in existing_indexes:
                op.drop_index(name, table_name="notifications")
        notification_columns = {
            column["name"] for column in inspector.get_columns("notifications")
        }
        with op.batch_alter_table("notifications") as batch:
            for column in ("sent_at", "target_device_id", "data_json", "kind"):
                if column in notification_columns:
                    batch.drop_column(column)

    if inspector.has_table("guard_devices"):
        guard_indexes = {
            index["name"] for index in inspector.get_indexes("guard_devices")
        }
        if "ix_guard_devices_fcm_token" in guard_indexes:
            op.drop_index("ix_guard_devices_fcm_token", table_name="guard_devices")
        guard_columns = {
            column["name"] for column in inspector.get_columns("guard_devices")
        }
        with op.batch_alter_table("guard_devices") as batch:
            for column in ("push_token_updated_at", "fcm_token"):
                if column in guard_columns:
                    batch.drop_column(column)

    if inspector.has_table("users"):
        user_columns = {column["name"] for column in inspector.get_columns("users")}
        with op.batch_alter_table("users") as batch:
            for column in ("blocked_by_user_id", "blocked_reason", "blocked_at"):
                if column in user_columns:
                    batch.drop_column(column)

    for table in ("app_activity_events", "app_config", "app_releases"):
        if sa.inspect(op.get_bind()).has_table(table):
            op.drop_table(table)
