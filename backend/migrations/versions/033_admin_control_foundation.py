"""Admin Control foundation: auth epoch, admin devices/sessions/MFA, step-up, push outbox, auth throttles.

Revision ID: 033_admin_control_foundation
Revises: 032_seed_app_release_1616
Create Date: 2027-01-02
"""
from __future__ import annotations

import sqlalchemy as sa
from alembic import op

revision = "033_admin_control_foundation"
down_revision = "032_seed_app_release_1616"
branch_labels = None
depends_on = None


def _has_table(name: str) -> bool:
    return sa.inspect(op.get_bind()).has_table(name)


def _has_column(table: str, column: str) -> bool:
    inspector = sa.inspect(op.get_bind())
    if not inspector.has_table(table):
        return False
    return column in {item["name"] for item in inspector.get_columns(table)}


def upgrade() -> None:
    bind = op.get_bind()

    if _has_table("users"):
        if not _has_column("users", "auth_epoch"):
            op.add_column(
                "users",
                sa.Column(
                    "auth_epoch",
                    sa.Integer(),
                    nullable=False,
                    server_default="0",
                ),
            )
        if not _has_column("users", "must_change_password"):
            op.add_column(
                "users",
                sa.Column(
                    "must_change_password",
                    sa.Boolean(),
                    nullable=False,
                    server_default=sa.false(),
                ),
            )
        if not _has_column("users", "last_login_at"):
            op.add_column("users", sa.Column("last_login_at", sa.DateTime(timezone=True)))
        if not _has_column("users", "deleted_by_user_id"):
            op.add_column("users", sa.Column("deleted_by_user_id", sa.String(36)))
        if not _has_column("users", "purge_after"):
            op.add_column("users", sa.Column("purge_after", sa.DateTime(timezone=True)))

    if not _has_table("admin_devices"):
        op.create_table(
            "admin_devices",
            sa.Column("id", sa.String(36), primary_key=True),
            sa.Column(
                "user_id",
                sa.String(36),
                sa.ForeignKey("users.id", ondelete="CASCADE"),
                nullable=False,
            ),
            sa.Column("device_id", sa.String(64), nullable=False),
            sa.Column(
                "label",
                sa.String(120),
                nullable=False,
                server_default="Android device",
            ),
            sa.Column(
                "platform",
                sa.String(24),
                nullable=False,
                server_default="android",
            ),
            sa.Column("public_key_pem", sa.Text()),
            sa.Column(
                "key_algorithm",
                sa.String(24),
                nullable=False,
                server_default="ES256",
            ),
            sa.Column(
                "hardware_backed",
                sa.Boolean(),
                nullable=False,
                server_default=sa.false(),
            ),
            sa.Column(
                "strongbox",
                sa.Boolean(),
                nullable=False,
                server_default=sa.false(),
            ),
            sa.Column("attestation_summary", sa.JSON()),
            sa.Column(
                "status",
                sa.String(24),
                nullable=False,
                server_default="pending",
            ),
            sa.Column("enrollment_nonce", sa.String(128)),
            sa.Column("enrollment_expires_at", sa.DateTime(timezone=True)),
            sa.Column("approved_at", sa.DateTime(timezone=True)),
            sa.Column("approved_by_user_id", sa.String(36)),
            sa.Column("fcm_token", sa.String(512)),
            sa.Column("fcm_token_updated_at", sa.DateTime(timezone=True)),
            sa.Column(
                "push_enabled",
                sa.Boolean(),
                nullable=False,
                server_default=sa.true(),
            ),
            sa.Column("notify_categories", sa.JSON()),
            sa.Column("last_used_at", sa.DateTime(timezone=True)),
            sa.Column("revoked_at", sa.DateTime(timezone=True)),
            sa.Column("revoked_reason", sa.String(255)),
            sa.Column("created_at", sa.DateTime(timezone=True)),
            sa.Column("updated_at", sa.DateTime(timezone=True)),
        )
        op.create_index("ix_admin_devices_user_id", "admin_devices", ["user_id"])
        op.create_index("ix_admin_devices_status", "admin_devices", ["status"])
        op.create_index("ix_admin_devices_fcm_token", "admin_devices", ["fcm_token"])
        op.create_index(
            "ux_admin_devices_user_device",
            "admin_devices",
            ["user_id", "device_id"],
            unique=True,
        )

    if not _has_table("auth_sessions"):
        op.create_table(
            "auth_sessions",
            sa.Column("id", sa.String(36), primary_key=True),
            sa.Column(
                "user_id",
                sa.String(36),
                sa.ForeignKey("users.id", ondelete="CASCADE"),
                nullable=False,
            ),
            sa.Column(
                "admin_device_id",
                sa.String(36),
                sa.ForeignKey("admin_devices.id", ondelete="SET NULL"),
            ),
            sa.Column("refresh_jti", sa.String(64), nullable=False),
            sa.Column("refresh_token_hash", sa.String(64), nullable=False),
            sa.Column("ip", sa.String(64)),
            sa.Column("user_agent", sa.String(255)),
            sa.Column("created_at", sa.DateTime(timezone=True)),
            sa.Column("last_used_at", sa.DateTime(timezone=True)),
            sa.Column("idle_expires_at", sa.DateTime(timezone=True), nullable=False),
            sa.Column("absolute_expires_at", sa.DateTime(timezone=True), nullable=False),
            sa.Column("revoked_at", sa.DateTime(timezone=True)),
            sa.Column("revoked_reason", sa.String(64)),
        )
        op.create_index("ix_auth_sessions_user_id", "auth_sessions", ["user_id"])
        op.create_index(
            "ix_auth_sessions_admin_device_id", "auth_sessions", ["admin_device_id"]
        )
        op.create_index(
            "ix_auth_sessions_refresh_token_hash",
            "auth_sessions",
            ["refresh_token_hash"],
        )
        op.create_index("ix_auth_sessions_revoked_at", "auth_sessions", ["revoked_at"])

    if not _has_table("admin_mfa_credentials"):
        op.create_table(
            "admin_mfa_credentials",
            sa.Column("id", sa.String(36), primary_key=True),
            sa.Column(
                "user_id",
                sa.String(36),
                sa.ForeignKey("users.id", ondelete="CASCADE"),
                nullable=False,
            ),
            sa.Column("totp_secret_encrypted", sa.Text(), nullable=False),
            sa.Column(
                "is_confirmed",
                sa.Boolean(),
                nullable=False,
                server_default=sa.false(),
            ),
            sa.Column("confirmed_at", sa.DateTime(timezone=True)),
            sa.Column("last_used_step", sa.String(32)),
            sa.Column("created_at", sa.DateTime(timezone=True)),
            sa.Column("updated_at", sa.DateTime(timezone=True)),
        )
        op.create_index(
            "ix_admin_mfa_credentials_user_id",
            "admin_mfa_credentials",
            ["user_id"],
            unique=True,
        )

    if not _has_table("admin_recovery_codes"):
        op.create_table(
            "admin_recovery_codes",
            sa.Column("id", sa.String(36), primary_key=True),
            sa.Column(
                "user_id",
                sa.String(36),
                sa.ForeignKey("users.id", ondelete="CASCADE"),
                nullable=False,
            ),
            sa.Column("code_hash", sa.String(64), nullable=False),
            sa.Column("used_at", sa.DateTime(timezone=True)),
            sa.Column("created_at", sa.DateTime(timezone=True)),
        )
        op.create_index(
            "ix_admin_recovery_codes_user_id", "admin_recovery_codes", ["user_id"]
        )
        op.create_index(
            "ix_admin_recovery_codes_code_hash",
            "admin_recovery_codes",
            ["code_hash"],
            unique=True,
        )

    if not _has_table("step_up_challenges"):
        op.create_table(
            "step_up_challenges",
            sa.Column("id", sa.String(36), primary_key=True),
            sa.Column(
                "user_id",
                sa.String(36),
                sa.ForeignKey("users.id", ondelete="CASCADE"),
                nullable=False,
            ),
            sa.Column(
                "session_id",
                sa.String(36),
                sa.ForeignKey("auth_sessions.id", ondelete="CASCADE"),
                nullable=False,
            ),
            sa.Column(
                "admin_device_id",
                sa.String(36),
                sa.ForeignKey("admin_devices.id", ondelete="CASCADE"),
                nullable=False,
            ),
            sa.Column("action", sa.String(80), nullable=False),
            sa.Column("target", sa.String(128), nullable=False, server_default=""),
            sa.Column("body_hash", sa.String(64), nullable=False),
            sa.Column("nonce", sa.String(64), nullable=False),
            sa.Column("expires_at", sa.DateTime(timezone=True), nullable=False),
            sa.Column("consumed_at", sa.DateTime(timezone=True)),
            sa.Column("created_at", sa.DateTime(timezone=True)),
        )
        op.create_index("ix_step_up_challenges_user_id", "step_up_challenges", ["user_id"])
        op.create_index(
            "ix_step_up_challenges_session_id", "step_up_challenges", ["session_id"]
        )
        op.create_index(
            "ix_step_up_challenges_admin_device_id",
            "step_up_challenges",
            ["admin_device_id"],
        )
        op.create_index(
            "ix_step_up_challenges_action", "step_up_challenges", ["action"]
        )
        op.create_index(
            "ix_step_up_challenges_expires_at", "step_up_challenges", ["expires_at"]
        )

    if not _has_table("admin_push_outbox"):
        op.create_table(
            "admin_push_outbox",
            sa.Column("id", sa.String(36), primary_key=True),
            sa.Column(
                "alert_id",
                sa.String(36),
                sa.ForeignKey("admin_alerts.id", ondelete="CASCADE"),
                nullable=False,
            ),
            sa.Column(
                "admin_user_id",
                sa.String(36),
                sa.ForeignKey("users.id", ondelete="CASCADE"),
                nullable=False,
            ),
            sa.Column("payload", sa.JSON()),
            sa.Column(
                "status",
                sa.String(16),
                nullable=False,
                server_default="pending",
            ),
            sa.Column("attempts", sa.Integer(), nullable=False, server_default="0"),
            sa.Column("last_error", sa.String(255)),
            sa.Column("next_attempt_at", sa.DateTime(timezone=True)),
            sa.Column("processed_at", sa.DateTime(timezone=True)),
            sa.Column("created_at", sa.DateTime(timezone=True)),
        )
        op.create_index(
            "ix_admin_push_outbox_alert_id", "admin_push_outbox", ["alert_id"]
        )
        op.create_index(
            "ix_admin_push_outbox_admin_user_id", "admin_push_outbox", ["admin_user_id"]
        )
        op.create_index("ix_admin_push_outbox_status", "admin_push_outbox", ["status"])
        op.create_index(
            "ix_admin_push_outbox_next_attempt_at",
            "admin_push_outbox",
            ["next_attempt_at"],
        )
        op.create_index(
            "ix_admin_push_outbox_created_at", "admin_push_outbox", ["created_at"]
        )

    if not _has_table("auth_throttles"):
        op.create_table(
            "auth_throttles",
            sa.Column("key", sa.String(160), primary_key=True),
            sa.Column("failures", sa.Integer(), nullable=False, server_default="0"),
            sa.Column("window_started_at", sa.DateTime(timezone=True)),
            sa.Column("locked_until", sa.DateTime(timezone=True)),
            sa.Column("updated_at", sa.DateTime(timezone=True)),
        )

    if _has_table("users"):
        super_admin = bind.execute(
            sa.text("SELECT id FROM users WHERE role = 'super_admin' LIMIT 1")
        ).first()
        if super_admin is None:
            earliest_admin = bind.execute(
                sa.text(
                    "SELECT id FROM users "
                    "WHERE role = 'admin' AND is_active = :active "
                    "AND deleted_at IS NULL "
                    "ORDER BY created_at ASC, id ASC LIMIT 1"
                ),
                {"active": True},
            ).first()
            if earliest_admin is not None:
                bind.execute(
                    sa.text("UPDATE users SET role = 'super_admin' WHERE id = :id"),
                    {"id": earliest_admin[0]},
                )


def downgrade() -> None:
    bind = op.get_bind()
    for table in (
        "auth_throttles",
        "admin_push_outbox",
        "step_up_challenges",
        "admin_recovery_codes",
        "admin_mfa_credentials",
        "auth_sessions",
        "admin_devices",
    ):
        if _has_table(table):
            op.drop_table(table)

    if _has_table("users"):
        bind.execute(sa.text("UPDATE users SET role = 'admin' WHERE role = 'super_admin'"))
        for column in (
            "purge_after",
            "deleted_by_user_id",
            "last_login_at",
            "must_change_password",
            "auth_epoch",
        ):
            if _has_column("users", column):
                op.drop_column("users", column)
