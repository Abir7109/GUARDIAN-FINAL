"""Scope offline idempotency keys per tenant.

Global unique constraints on client-supplied idempotency keys allowed one
account to collide with (or read back) another account's records. The API now
scopes every deduplication lookup by owner, so the database constraints must
match: client keys are unique per user/incident/device instead of globally.

Revision ID: 003_tenant_scoped_idempotency
Revises: 002_guard_live_location
Create Date: 2026-11-28
"""
from __future__ import annotations

import sqlalchemy as sa
from alembic import op

revision = "003_tenant_scoped_idempotency"
down_revision = "002_guard_live_location"
branch_labels = None
depends_on = None

# (table, legacy global unique index name, columns for downgrade recreation)
LEGACY_UNIQUE_INDEXES = [
    ("incidents", "ix_incidents_client_incident_id", ["client_incident_id"]),
    ("incident_events", "ix_incident_events_client_event_id", ["client_event_id"]),
    ("sync_events", "ix_sync_events_client_event_id", ["client_event_id"]),
    ("guard_events", "ix_guard_events_client_event_id", ["client_event_id"]),
]

# (table, composite unique index name, columns)
SCOPED_UNIQUE_INDEXES = [
    ("incidents", "ux_incidents_user_client_incident", ["user_id", "client_incident_id"]),
    (
        "incident_events",
        "ux_incident_events_incident_client_event",
        ["incident_id", "client_event_id"],
    ),
    ("sync_events", "ux_sync_events_user_client_event", ["user_id", "client_event_id"]),
    (
        "guard_events",
        "ux_guard_events_device_client_event",
        ["device_id", "client_event_id"],
    ),
]


def _index_names(table_name: str) -> set[str]:
    inspector = sa.inspect(op.get_bind())
    try:
        return {index["name"] for index in inspector.get_indexes(table_name)}
    except sa.exc.NoSuchTableError:
        return set()


def upgrade() -> None:
    for table_name, legacy_name, _ in LEGACY_UNIQUE_INDEXES:
        if legacy_name in _index_names(table_name):
            op.drop_index(legacy_name, table_name=table_name)

    for table_name, index_name, columns in SCOPED_UNIQUE_INDEXES:
        if index_name not in _index_names(table_name):
            op.create_index(index_name, table_name, columns, unique=True)


def downgrade() -> None:
    for table_name, index_name, _ in SCOPED_UNIQUE_INDEXES:
        if index_name in _index_names(table_name):
            op.drop_index(index_name, table_name=table_name)

    for table_name, legacy_name, columns in LEGACY_UNIQUE_INDEXES:
        if legacy_name not in _index_names(table_name):
            op.create_index(legacy_name, table_name, columns, unique=True)
