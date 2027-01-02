from __future__ import annotations

import uuid
from datetime import datetime, timezone
from typing import Optional

from sqlalchemy import (
    Boolean,
    DateTime,
    Float,
    ForeignKey,
    Index,
    Integer,
    JSON,
    LargeBinary,
    String,
    Text,
    false,
)
from sqlalchemy.orm import Mapped, mapped_column, relationship

from app.core.database import Base


def utcnow() -> datetime:
    return datetime.now(timezone.utc)


def new_uuid() -> str:
    return str(uuid.uuid4())


class User(Base):
    __tablename__ = "users"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    email: Mapped[str] = mapped_column(String(255), unique=True, index=True, nullable=False)
    phone: Mapped[Optional[str]] = mapped_column(String(32), index=True)
    password_hash: Mapped[str] = mapped_column(String(255), nullable=False)
    role: Mapped[str] = mapped_column(String(32), default="user", nullable=False)  # user, reviewer, admin
    is_active: Mapped[bool] = mapped_column(Boolean, default=True, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)
    deleted_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    blocked_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    blocked_reason: Mapped[Optional[str]] = mapped_column(String(500))
    blocked_by_user_id: Mapped[Optional[str]] = mapped_column(String(36))
    auth_epoch: Mapped[int] = mapped_column(Integer, default=0, server_default="0", nullable=False)
    must_change_password: Mapped[bool] = mapped_column(
        Boolean, default=False, server_default="0", nullable=False
    )
    last_login_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    deleted_by_user_id: Mapped[Optional[str]] = mapped_column(String(36))
    purge_after: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))

    profile: Mapped[Optional["UserProfile"]] = relationship(back_populates="user", uselist=False)


class UserProfile(Base):
    __tablename__ = "user_profiles"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), unique=True, nullable=False)
    full_name: Mapped[str] = mapped_column(String(160), nullable=False)
    preferred_language: Mapped[str] = mapped_column(String(8), default="en", nullable=False)  # en | bn
    district: Mapped[Optional[str]] = mapped_column(String(100))
    consent_location_capture: Mapped[bool] = mapped_column(Boolean, default=False)
    consent_ai_processing: Mapped[bool] = mapped_column(Boolean, default=True)
    notify_push: Mapped[bool] = mapped_column(Boolean, default=True)
    notify_sync_alerts: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)

    user: Mapped["User"] = relationship(back_populates="profile")


class Device(Base):
    __tablename__ = "devices"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False)
    brand: Mapped[str] = mapped_column(String(80), nullable=False)
    model: Mapped[str] = mapped_column(String(120), nullable=False)
    color: Mapped[Optional[str]] = mapped_column(String(60))
    os_type: Mapped[str] = mapped_column(String(24), default="android", nullable=False)
    imei_encrypted: Mapped[Optional[str]] = mapped_column(Text)
    imei_last4: Mapped[Optional[str]] = mapped_column(String(4))
    sim_operator: Mapped[Optional[str]] = mapped_column(String(64))
    is_primary: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)
    deleted_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))


class Incident(Base):
    __tablename__ = "incidents"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False)
    device_id: Mapped[Optional[str]] = mapped_column(ForeignKey("devices.id", ondelete="SET NULL"))
    client_incident_id: Mapped[Optional[str]] = mapped_column(String(64))
    category: Mapped[str] = mapped_column(String(48), nullable=False)  # lost_phone, suspected_theft, snatching, sim_compromise
    status: Mapped[str] = mapped_column(String(48), default="draft", index=True, nullable=False)
    title: Mapped[str] = mapped_column(String(200), nullable=False)
    description: Mapped[str] = mapped_column(Text, default="", nullable=False)
    occurred_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    device_brand: Mapped[Optional[str]] = mapped_column(String(80))
    device_model: Mapped[Optional[str]] = mapped_column(String(120))
    imei_encrypted: Mapped[Optional[str]] = mapped_column(Text)
    imei_last4: Mapped[Optional[str]] = mapped_column(String(4))
    trigger_channel: Mapped[Optional[str]] = mapped_column(String(32))
    trigger_sender_encrypted: Mapped[Optional[str]] = mapped_column(Text)
    trigger_sender_masked: Mapped[Optional[str]] = mapped_column(String(120))
    trigger_sender_phone_encrypted: Mapped[Optional[str]] = mapped_column(Text)
    trigger_package: Mapped[Optional[str]] = mapped_column(String(120))
    ai_summary: Mapped[Optional[str]] = mapped_column(Text)
    missing_fields: Mapped[list] = mapped_column(JSON, default=list)
    review_status: Mapped[str] = mapped_column(String(48), default="not_submitted")
    reviewer_notes: Mapped[Optional[str]] = mapped_column(Text)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)
    deleted_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))

    events: Mapped[list["IncidentEvent"]] = relationship(back_populates="incident", cascade="all, delete-orphan")
    locations: Mapped[list["IncidentLocation"]] = relationship(back_populates="incident", cascade="all, delete-orphan")
    evidence: Mapped[list["IncidentEvidence"]] = relationship(back_populates="incident", cascade="all, delete-orphan")

    __table_args__ = (
        Index("ux_incidents_user_client_incident", "user_id", "client_incident_id", unique=True),
    )


class IncidentEvent(Base):
    __tablename__ = "incident_events"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    incident_id: Mapped[str] = mapped_column(ForeignKey("incidents.id", ondelete="CASCADE"), index=True, nullable=False)
    client_event_id: Mapped[Optional[str]] = mapped_column(String(64))
    event_type: Mapped[str] = mapped_column(String(48), nullable=False)
    note: Mapped[str] = mapped_column(Text, nullable=False)
    actor_role: Mapped[str] = mapped_column(String(32), default="user")
    event_timestamp: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)

    incident: Mapped["Incident"] = relationship(back_populates="events")

    __table_args__ = (
        Index(
            "ux_incident_events_incident_client_event",
            "incident_id",
            "client_event_id",
            unique=True,
        ),
    )


class IncidentLocation(Base):
    __tablename__ = "incident_locations"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    incident_id: Mapped[str] = mapped_column(ForeignKey("incidents.id", ondelete="CASCADE"), index=True, nullable=False)
    location_label: Mapped[Optional[str]] = mapped_column(String(255))
    coordinates_encrypted: Mapped[Optional[str]] = mapped_column(Text)
    accuracy_meters: Mapped[Optional[float]] = mapped_column(Float)
    consent_granted: Mapped[bool] = mapped_column(Boolean, default=False)
    captured_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)

    incident: Mapped["Incident"] = relationship(back_populates="locations")


class IncidentEvidence(Base):
    __tablename__ = "incident_evidence"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    incident_id: Mapped[str] = mapped_column(ForeignKey("incidents.id", ondelete="CASCADE"), index=True, nullable=False)
    evidence_type: Mapped[str] = mapped_column(String(48), default="document_note")
    file_name: Mapped[str] = mapped_column(String(255), nullable=False)
    mime_type: Mapped[Optional[str]] = mapped_column(String(120))
    sha256_hash: Mapped[Optional[str]] = mapped_column(String(64))
    notes: Mapped[Optional[str]] = mapped_column(Text)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)

    incident: Mapped["Incident"] = relationship(back_populates="evidence")


class ProtectionChecklist(Base):
    __tablename__ = "protection_checklists"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False)
    incident_id: Mapped[Optional[str]] = mapped_column(ForeignKey("incidents.id", ondelete="CASCADE"), index=True)
    title: Mapped[str] = mapped_column(String(160), default="Guardian Protection Workflow")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)

    items: Mapped[list["ChecklistItem"]] = relationship(back_populates="checklist", cascade="all, delete-orphan")


class ChecklistItem(Base):
    __tablename__ = "checklist_items"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    checklist_id: Mapped[str] = mapped_column(ForeignKey("protection_checklists.id", ondelete="CASCADE"), index=True)
    category: Mapped[str] = mapped_column(String(48), nullable=False)
    sort_order: Mapped[int] = mapped_column(Integer, default=0)
    title: Mapped[str] = mapped_column(String(180), nullable=False)
    what_to_do: Mapped[str] = mapped_column(Text, nullable=False)
    why_it_matters: Mapped[str] = mapped_column(Text, nullable=False)
    official_url: Mapped[Optional[str]] = mapped_column(String(512))
    is_completed: Mapped[bool] = mapped_column(Boolean, default=False)
    completed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    notes: Mapped[Optional[str]] = mapped_column(Text)

    checklist: Mapped["ProtectionChecklist"] = relationship(back_populates="items")


class TrustedContact(Base):
    __tablename__ = "trusted_contacts"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False)
    name: Mapped[str] = mapped_column(String(120), nullable=False)
    relationship_label: Mapped[str] = mapped_column(String(60), default="Family")
    phone_masked: Mapped[str] = mapped_column(String(32), nullable=False)
    phone_encrypted: Mapped[str] = mapped_column(Text, nullable=False)
    client_contact_id: Mapped[Optional[str]] = mapped_column(String(64), index=True)
    is_primary_emergency: Mapped[bool] = mapped_column(Boolean, default=False, index=True)
    emergency_consent: Mapped[bool] = mapped_column(Boolean, default=False)
    preferred_language: Mapped[str] = mapped_column(String(8), default="en")
    is_verified: Mapped[bool] = mapped_column(Boolean, default=False)
    notify_sms_consent: Mapped[bool] = mapped_column(Boolean, default=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)

    __table_args__ = (
        Index(
            "ux_trusted_contacts_user_client_contact",
            "user_id",
            "client_contact_id",
            unique=True,
        ),
    )


class EmergencyContactAlert(Base):
    """One escalation attempt per incident/contact, including secure PDF link state."""

    __tablename__ = "emergency_contact_alerts"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    incident_id: Mapped[str] = mapped_column(
        ForeignKey("incidents.id", ondelete="CASCADE"), index=True, nullable=False
    )
    contact_id: Mapped[str] = mapped_column(
        ForeignKey("trusted_contacts.id", ondelete="CASCADE"), index=True, nullable=False
    )
    user_id: Mapped[str] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    report_draft_id: Mapped[Optional[str]] = mapped_column(
        ForeignKey("report_drafts.id", ondelete="SET NULL"), index=True
    )
    status: Mapped[str] = mapped_column(String(32), default="pending", index=True)
    provider: Mapped[str] = mapped_column(String(24), default="mock")
    voice_call_sid: Mapped[Optional[str]] = mapped_column(String(64))
    sms_message_sid: Mapped[Optional[str]] = mapped_column(String(64))
    to_masked: Mapped[Optional[str]] = mapped_column(String(32))
    link_token_hash: Mapped[Optional[str]] = mapped_column(String(64), unique=True, index=True)
    link_expires_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    download_count: Mapped[int] = mapped_column(Integer, default=0)
    last_downloaded_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    error_code: Mapped[Optional[str]] = mapped_column(String(64))
    error_detail: Mapped[Optional[str]] = mapped_column(Text)
    triggered_by_role: Mapped[str] = mapped_column(String(24), default="autopilot")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)

    __table_args__ = (
        Index(
            "ux_emergency_contact_alerts_incident_contact",
            "incident_id",
            "contact_id",
            unique=True,
        ),
    )


class ContactShare(Base):
    __tablename__ = "contact_shares"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    incident_id: Mapped[str] = mapped_column(ForeignKey("incidents.id", ondelete="CASCADE"), index=True, nullable=False)
    contact_id: Mapped[str] = mapped_column(ForeignKey("trusted_contacts.id", ondelete="CASCADE"), index=True, nullable=False)
    consent_confirmed: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    include_location: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    revoked_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    shared_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class EmergencyResource(Base):
    __tablename__ = "emergency_resources"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    name: Mapped[str] = mapped_column(String(200), nullable=False)
    category: Mapped[str] = mapped_column(String(64), index=True, nullable=False)
    address: Mapped[Optional[str]] = mapped_column(String(300))
    contact_number: Mapped[str] = mapped_column(String(64), nullable=False)
    source_url: Mapped[str] = mapped_column(String(512), nullable=False)
    verification_date: Mapped[str] = mapped_column(String(32), nullable=False)
    is_verified: Mapped[bool] = mapped_column(Boolean, default=True)
    latitude: Mapped[Optional[float]] = mapped_column(Float)
    longitude: Mapped[Optional[float]] = mapped_column(Float)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class ReportDraft(Base):
    __tablename__ = "report_drafts"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    incident_id: Mapped[str] = mapped_column(ForeignKey("incidents.id", ondelete="CASCADE"), index=True, nullable=False)
    version: Mapped[int] = mapped_column(Integer, default=1)
    is_official_gd: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    structured_payload: Mapped[dict] = mapped_column(JSON, nullable=False)
    draft_text: Mapped[str] = mapped_column(Text, nullable=False)
    # on_device | backend_ai | manual
    source: Mapped[str] = mapped_column(String(32), default="manual", nullable=False)
    user_verified: Mapped[bool] = mapped_column(Boolean, default=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class ReportReview(Base):
    __tablename__ = "report_reviews"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    incident_id: Mapped[str] = mapped_column(ForeignKey("incidents.id", ondelete="CASCADE"), index=True, nullable=False)
    reviewer_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), nullable=False)
    decision: Mapped[str] = mapped_column(String(48), nullable=False)
    notes: Mapped[str] = mapped_column(Text, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class KnowledgeDocument(Base):
    __tablename__ = "knowledge_documents"

    id: Mapped[str] = mapped_column(String(64), primary_key=True)
    title: Mapped[str] = mapped_column(String(255), nullable=False)
    publisher: Mapped[str] = mapped_column(String(160), nullable=False)
    source_url: Mapped[str] = mapped_column(String(512), nullable=False)
    date_retrieved: Mapped[str] = mapped_column(String(32), nullable=False)
    last_verified: Mapped[str] = mapped_column(String(32), nullable=False)
    language: Mapped[str] = mapped_column(String(24), default="bilingual")
    jurisdiction: Mapped[str] = mapped_column(String(32), default="BD")
    version: Mapped[str] = mapped_column(String(32), default="1.0")
    trust_level: Mapped[str] = mapped_column(String(32), default="official")
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)
    content: Mapped[str] = mapped_column(Text, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)


class KnowledgeChunk(Base):
    __tablename__ = "knowledge_chunks"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    document_id: Mapped[str] = mapped_column(ForeignKey("knowledge_documents.id", ondelete="CASCADE"), index=True)
    chunk_index: Mapped[int] = mapped_column(Integer, nullable=False)
    content: Mapped[str] = mapped_column(Text, nullable=False)
    language: Mapped[str] = mapped_column(String(24), default="en")
    embedding_json: Mapped[list] = mapped_column(JSON, default=list)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class ModelVersion(Base):
    __tablename__ = "model_versions"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    version_tag: Mapped[str] = mapped_column(String(64), unique=True, nullable=False)
    task_name: Mapped[str] = mapped_column(String(64), nullable=False)
    algorithm: Mapped[str] = mapped_column(String(80), nullable=False)
    metrics_json: Mapped[dict] = mapped_column(JSON, default=dict)
    artifact_path: Mapped[str] = mapped_column(String(255), nullable=False)
    is_active: Mapped[bool] = mapped_column(Boolean, default=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class ModelPrediction(Base):
    __tablename__ = "model_predictions"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    model_version_id: Mapped[Optional[str]] = mapped_column(ForeignKey("model_versions.id", ondelete="SET NULL"))
    incident_id: Mapped[Optional[str]] = mapped_column(ForeignKey("incidents.id", ondelete="SET NULL"))
    task_name: Mapped[str] = mapped_column(String(64), nullable=False)
    predicted_label: Mapped[str] = mapped_column(String(80), nullable=False)
    confidence: Mapped[float] = mapped_column(Float, nullable=False)
    anomaly_score: Mapped[Optional[float]] = mapped_column(Float)
    explanation_json: Mapped[dict] = mapped_column(JSON, default=dict)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class AIInteraction(Base):
    __tablename__ = "ai_interactions"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[Optional[str]] = mapped_column(ForeignKey("users.id", ondelete="SET NULL"), index=True)
    incident_id: Mapped[Optional[str]] = mapped_column(ForeignKey("incidents.id", ondelete="SET NULL"))
    feature: Mapped[str] = mapped_column(String(48), nullable=False)
    provider: Mapped[str] = mapped_column(String(32), nullable=False)
    model_name: Mapped[str] = mapped_column(String(80), nullable=False)
    used_fallback: Mapped[bool] = mapped_column(Boolean, default=False)
    latency_ms: Mapped[float] = mapped_column(Float, default=0.0)
    prompt_tokens: Mapped[int] = mapped_column(Integer, default=0)
    completion_tokens: Mapped[int] = mapped_column(Integer, default=0)
    status: Mapped[str] = mapped_column(String(24), default="success")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class Notification(Base):
    __tablename__ = "notifications"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False)
    title: Mapped[str] = mapped_column(String(160), nullable=False)
    body: Mapped[str] = mapped_column(Text, nullable=False)
    is_read: Mapped[bool] = mapped_column(Boolean, default=False)
    kind: Mapped[str] = mapped_column(String(32), default="admin", index=True)
    data_json: Mapped[dict] = mapped_column(JSON, default=dict)
    target_device_id: Mapped[Optional[str]] = mapped_column(String(36), index=True)
    batch_id: Mapped[Optional[str]] = mapped_column(String(36), index=True)
    revoked_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    revoked_by_user_id: Mapped[Optional[str]] = mapped_column(String(36))
    deleted_by_user_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    sent_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class GdIntakeLink(Base):
    __tablename__ = "gd_intake_links"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    incident_id: Mapped[str] = mapped_column(
        ForeignKey("incidents.id", ondelete="CASCADE"), index=True, nullable=False
    )
    user_id: Mapped[str] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    report_draft_id: Mapped[Optional[str]] = mapped_column(
        ForeignKey("report_drafts.id", ondelete="SET NULL"), index=True
    )
    token_hash: Mapped[str] = mapped_column(String(64), unique=True, index=True, nullable=False)
    token_encrypted: Mapped[Optional[str]] = mapped_column(Text)
    channel: Mapped[str] = mapped_column(String(32), default="sms", nullable=False)
    recipient_kind: Mapped[str] = mapped_column(String(32), default="none", nullable=False)
    recipient_masked: Mapped[Optional[str]] = mapped_column(String(120))
    recipient_phone_encrypted: Mapped[Optional[str]] = mapped_column(Text)
    delivery_via: Mapped[Optional[str]] = mapped_column(String(32))
    status: Mapped[str] = mapped_column(String(32), default="created", index=True, nullable=False)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    opened_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    revoked_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utcnow, onupdate=utcnow
    )


class GdIntakeSubmission(Base):
    __tablename__ = "gd_intake_submissions"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    link_id: Mapped[str] = mapped_column(
        ForeignKey("gd_intake_links.id", ondelete="CASCADE"), unique=True, index=True, nullable=False
    )
    incident_id: Mapped[str] = mapped_column(
        ForeignKey("incidents.id", ondelete="CASCADE"), index=True, nullable=False
    )
    reporter_name: Mapped[str] = mapped_column(String(160), nullable=False)
    reporter_phone_encrypted: Mapped[str] = mapped_column(Text, nullable=False)
    reporter_phone_masked: Mapped[str] = mapped_column(String(64), nullable=False)
    imei_encrypted: Mapped[str] = mapped_column(Text, nullable=False)
    imei_last4: Mapped[str] = mapped_column(String(4), nullable=False)
    device_brand: Mapped[Optional[str]] = mapped_column(String(80))
    device_model: Mapped[Optional[str]] = mapped_column(String(120))
    occurred_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    location_label: Mapped[Optional[str]] = mapped_column(String(255))
    thana: Mapped[Optional[str]] = mapped_column(String(120))
    district: Mapped[Optional[str]] = mapped_column(String(120))
    narrative: Mapped[Optional[str]] = mapped_column(Text)
    nid_encrypted: Mapped[Optional[str]] = mapped_column(Text)
    already_filed_gd: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    gd_number: Mapped[Optional[str]] = mapped_column(String(120))
    gd_date: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    gd_thana: Mapped[Optional[str]] = mapped_column(String(120))
    notes: Mapped[Optional[str]] = mapped_column(Text)
    structured_json: Mapped[dict] = mapped_column(JSON, default=dict)
    status: Mapped[str] = mapped_column(String(32), default="submitted", index=True, nullable=False)
    final_report_draft_id: Mapped[Optional[str]] = mapped_column(
        ForeignKey("report_drafts.id", ondelete="SET NULL"), index=True
    )
    final_token_hash: Mapped[Optional[str]] = mapped_column(String(64), unique=True, index=True)
    final_token_encrypted: Mapped[Optional[str]] = mapped_column(Text)
    final_expires_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    processing_error: Mapped[Optional[str]] = mapped_column(Text)
    submitted_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    processed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utcnow, onupdate=utcnow
    )


class GdIntakeAttachment(Base):
    __tablename__ = "gd_intake_attachments"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    submission_id: Mapped[str] = mapped_column(
        ForeignKey("gd_intake_submissions.id", ondelete="CASCADE"), index=True, nullable=False
    )
    incident_id: Mapped[str] = mapped_column(
        ForeignKey("incidents.id", ondelete="CASCADE"), index=True, nullable=False
    )
    kind: Mapped[str] = mapped_column(String(32), default="other", nullable=False)
    file_name: Mapped[str] = mapped_column(String(255), nullable=False)
    mime_type: Mapped[str] = mapped_column(String(120), nullable=False)
    size_bytes: Mapped[int] = mapped_column(Integer, nullable=False)
    sha256_hash: Mapped[str] = mapped_column(String(64), nullable=False)
    data: Mapped[bytes] = mapped_column(LargeBinary, nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class GdIntakeMessage(Base):
    __tablename__ = "gd_intake_messages"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    link_id: Mapped[str] = mapped_column(
        ForeignKey("gd_intake_links.id", ondelete="CASCADE"), index=True, nullable=False
    )
    submission_id: Mapped[Optional[str]] = mapped_column(
        ForeignKey("gd_intake_submissions.id", ondelete="SET NULL"), index=True
    )
    kind: Mapped[str] = mapped_column(String(32), nullable=False)
    recipient_masked: Mapped[Optional[str]] = mapped_column(String(120))
    provider: Mapped[Optional[str]] = mapped_column(String(32))
    provider_message_id: Mapped[Optional[str]] = mapped_column(String(255))
    status: Mapped[str] = mapped_column(String(32), default="failed", nullable=False)
    error: Mapped[Optional[str]] = mapped_column(Text)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class AuditLog(Base):
    __tablename__ = "audit_logs"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    actor_user_id: Mapped[Optional[str]] = mapped_column(String(36), index=True)
    actor_role: Mapped[str] = mapped_column(String(32), default="system")
    action: Mapped[str] = mapped_column(String(80), index=True, nullable=False)
    resource_type: Mapped[str] = mapped_column(String(48), nullable=False)
    resource_id: Mapped[Optional[str]] = mapped_column(String(64))
    details: Mapped[dict] = mapped_column(JSON, default=dict)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, index=True)


class SyncEvent(Base):
    __tablename__ = "sync_events"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False)
    client_event_id: Mapped[str] = mapped_column(String(64), nullable=False)
    entity_type: Mapped[str] = mapped_column(String(48), nullable=False)
    status: Mapped[str] = mapped_column(String(24), default="processed")
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)

    __table_args__ = (
        Index("ux_sync_events_user_client_event", "user_id", "client_event_id", unique=True),
    )


class GuardDevice(Base):
    __tablename__ = "guard_devices"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False)
    device_fingerprint: Mapped[str] = mapped_column(String(96), unique=True, index=True, nullable=False)
    label: Mapped[str] = mapped_column(String(120), default="Android device")
    manufacturer: Mapped[Optional[str]] = mapped_column(String(80))
    brand: Mapped[Optional[str]] = mapped_column(String(80))
    model: Mapped[Optional[str]] = mapped_column(String(120))
    android_version: Mapped[Optional[str]] = mapped_column(String(32))
    app_version: Mapped[Optional[str]] = mapped_column(String(32))
    security_patch: Mapped[Optional[str]] = mapped_column(String(32))
    secure_lock: Mapped[bool] = mapped_column(Boolean, default=False)
    device_admin: Mapped[bool] = mapped_column(Boolean, default=False)
    accessibility_enabled: Mapped[bool] = mapped_column(Boolean, default=False)
    overlay_enabled: Mapped[bool] = mapped_column(Boolean, default=False)
    notification_listener: Mapped[bool] = mapped_column(Boolean, default=False)
    armed: Mapped[bool] = mapped_column(Boolean, default=False)
    lockdown_active: Mapped[bool] = mapped_column(Boolean, default=False)
    protection_service_running: Mapped[bool] = mapped_column(Boolean, default=False)
    sim_state: Mapped[Optional[str]] = mapped_column(String(32))
    battery_percent: Mapped[Optional[int]] = mapped_column(Integer)
    network_type: Mapped[Optional[str]] = mapped_column(String(32))
    last_ip: Mapped[Optional[str]] = mapped_column(String(64))
    last_latitude: Mapped[Optional[float]] = mapped_column(Float)
    last_longitude: Mapped[Optional[float]] = mapped_column(Float)
    last_location_accuracy: Mapped[Optional[float]] = mapped_column(Float)
    last_location_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    last_location_source: Mapped[Optional[str]] = mapped_column(String(32))
    location_sharing: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    last_seen_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, index=True)
    last_heartbeat_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    last_presence_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    fcm_token: Mapped[Optional[str]] = mapped_column(String(512), index=True)
    push_token_updated_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    uninstall_suspected_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    uninstall_suspected_reason: Mapped[Optional[str]] = mapped_column(String(32))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)


class GuardEvent(Base):
    __tablename__ = "guard_events"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    device_id: Mapped[str] = mapped_column(ForeignKey("guard_devices.id", ondelete="CASCADE"), index=True, nullable=False)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False)
    incident_id: Mapped[Optional[str]] = mapped_column(ForeignKey("incidents.id", ondelete="SET NULL"), index=True)
    client_event_id: Mapped[str] = mapped_column(String(64), nullable=False)
    event_type: Mapped[str] = mapped_column(String(64), index=True, nullable=False)
    severity: Mapped[str] = mapped_column(String(24), default="info")
    source: Mapped[Optional[str]] = mapped_column(String(32))
    note: Mapped[str] = mapped_column(Text, nullable=False)
    latitude: Mapped[Optional[float]] = mapped_column(Float)
    longitude: Mapped[Optional[float]] = mapped_column(Float)
    metadata_json: Mapped[dict] = mapped_column(JSON, default=dict)
    occurred_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)

    __table_args__ = (
        Index("ux_guard_events_device_client_event", "device_id", "client_event_id", unique=True),
    )


class GuardCommand(Base):
    __tablename__ = "guard_commands"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    device_id: Mapped[str] = mapped_column(ForeignKey("guard_devices.id", ondelete="CASCADE"), index=True, nullable=False)
    user_id: Mapped[str] = mapped_column(ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False)
    command: Mapped[str] = mapped_column(String(48), nullable=False)
    payload_json: Mapped[dict] = mapped_column(JSON, default=dict)
    status: Mapped[str] = mapped_column(String(24), default="pending", index=True)
    requested_by_user_id: Mapped[Optional[str]] = mapped_column(String(36))
    requested_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    delivered_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    acknowledged_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    expires_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    result: Mapped[Optional[str]] = mapped_column(String(255))
    last_error: Mapped[Optional[str]] = mapped_column(String(255))


class DeviceLog(Base):
    __tablename__ = "device_logs"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    device_id: Mapped[str] = mapped_column(String(96), index=True, nullable=False)
    device_label: Mapped[Optional[str]] = mapped_column(String(120))
    tester_name: Mapped[Optional[str]] = mapped_column(String(80), index=True)
    session_id: Mapped[Optional[str]] = mapped_column(String(64), index=True)
    app_version: Mapped[Optional[str]] = mapped_column(String(32))
    android_version: Mapped[Optional[str]] = mapped_column(String(64))
    client_log_id: Mapped[str] = mapped_column(String(64), nullable=False)
    level: Mapped[str] = mapped_column(String(16), default="info", index=True)
    tag: Mapped[str] = mapped_column(String(80), default="app", index=True)
    message: Mapped[str] = mapped_column(Text, default="", nullable=False)
    metadata_json: Mapped[dict] = mapped_column(JSON, default=dict)
    occurred_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, index=True)
    received_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, index=True)

    __table_args__ = (
        Index("ux_device_logs_device_client", "device_id", "client_log_id", unique=True),
        Index("ix_device_logs_received_level", "received_at", "level"),
        Index("ix_device_logs_tester_received", "tester_name", "received_at"),
    )


Index("ix_incidents_user_status", Incident.user_id, Incident.status)
Index("ix_guard_events_device_occurred", GuardEvent.device_id, GuardEvent.occurred_at)
Index("ix_guard_commands_device_status", GuardCommand.device_id, GuardCommand.status)


class GuardCaptureSession(Base):
    __tablename__ = "guard_capture_sessions"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    device_id: Mapped[Optional[str]] = mapped_column(
        ForeignKey("guard_devices.id", ondelete="SET NULL"), index=True
    )
    incident_id: Mapped[Optional[str]] = mapped_column(
        ForeignKey("incidents.id", ondelete="SET NULL"), index=True
    )
    view_token: Mapped[str] = mapped_column(String(64), unique=True, index=True, nullable=False)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)

    media: Mapped[list["GuardCaptureMedia"]] = relationship(
        back_populates="session", cascade="all, delete-orphan"
    )


class GuardCaptureMedia(Base):
    __tablename__ = "guard_capture_media"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    session_id: Mapped[str] = mapped_column(
        ForeignKey("guard_capture_sessions.id", ondelete="CASCADE"),
        index=True,
        nullable=False,
    )
    camera: Mapped[str] = mapped_column(String(16), nullable=False)
    mime_type: Mapped[str] = mapped_column(String(64), default="image/jpeg")
    size_bytes: Mapped[int] = mapped_column(Integer, nullable=False)
    sha256: Mapped[str] = mapped_column(String(64), nullable=False)
    captured_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    data: Mapped[bytes] = mapped_column(LargeBinary, nullable=False)

    session: Mapped["GuardCaptureSession"] = relationship(back_populates="media")


class AutopilotConfig(Base):
    """Singleton row holding the manually armed admin-autopilot configuration."""

    __tablename__ = "autopilot_config"

    id: Mapped[int] = mapped_column(Integer, primary_key=True, default=1)
    enabled: Mapped[bool] = mapped_column(Boolean, default=False)
    autonomy: Mapped[str] = mapped_column(String(24), default="draft")
    auto_gd_draft: Mapped[bool] = mapped_column(Boolean, default=True)
    auto_checkin: Mapped[bool] = mapped_column(Boolean, default=True)
    auto_emergency_contact: Mapped[bool] = mapped_column(Boolean, default=False)
    notify_admins: Mapped[bool] = mapped_column(Boolean, default=True)
    auto_location_ping: Mapped[bool] = mapped_column(Boolean, default=False)
    daily_token_budget: Mapped[int] = mapped_column(Integer, default=120_000)
    daily_call_budget: Mapped[int] = mapped_column(Integer, default=60)
    min_llm_interval_seconds: Mapped[int] = mapped_column(Integer, default=90)
    max_actions_per_hour: Mapped[int] = mapped_column(Integer, default=6)
    device_cooldown_minutes: Mapped[int] = mapped_column(Integer, default=10)
    offline_threshold_minutes: Mapped[int] = mapped_column(Integer, default=30)
    takeover_cycle_seconds: Mapped[int] = mapped_column(Integer, default=15)
    provider: Mapped[str] = mapped_column(String(24), default="gemini")
    model: Mapped[str] = mapped_column(String(80), default="gemini-3.5-flash-lite")
    fallback_model: Mapped[str] = mapped_column(String(80), default="openai/gpt-oss-20b")
    allow_paid_fallback: Mapped[bool] = mapped_column(Boolean, default=False)
    last_engaged_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    last_disengaged_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    last_tick_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    event_cursor_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    incident_scan_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)


class AutopilotActivity(Base):
    """Auditable autopilot activity feed shown in the dashboard."""

    __tablename__ = "autopilot_activity"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    kind: Mapped[str] = mapped_column(String(32), nullable=False, index=True)
    title: Mapped[str] = mapped_column(String(160), nullable=False)
    detail: Mapped[str] = mapped_column(Text, default="")
    status: Mapped[str] = mapped_column(String(24), default="info")
    incident_id: Mapped[Optional[str]] = mapped_column(String(36), index=True)
    device_id: Mapped[Optional[str]] = mapped_column(String(36), index=True)
    tokens_used: Mapped[int] = mapped_column(Integer, default=0)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, index=True)


class AppRelease(Base):
    """Installable Android build published from the admin dashboard."""

    __tablename__ = "app_releases"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    platform: Mapped[str] = mapped_column(String(16), default="android", nullable=False)
    version_code: Mapped[int] = mapped_column(Integer, nullable=False)
    version_name: Mapped[str] = mapped_column(String(32), nullable=False)
    min_supported_version_code: Mapped[int] = mapped_column(Integer, default=1, nullable=False)
    apk_url: Mapped[str] = mapped_column(String(1024), nullable=False)
    sha256: Mapped[Optional[str]] = mapped_column(String(64))
    size_bytes: Mapped[Optional[int]] = mapped_column(Integer)
    release_notes: Mapped[str] = mapped_column(Text, default="")
    is_active: Mapped[bool] = mapped_column(Boolean, default=True, index=True)
    push_pending: Mapped[bool] = mapped_column(
        Boolean, default=False, server_default=false(), nullable=False
    )
    push_announced_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    published_by_user_id: Mapped[Optional[str]] = mapped_column(String(36))
    published_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)

    __table_args__ = (
        Index("ux_app_releases_platform_version", "platform", "version_code", unique=True),
    )


class AppConfig(Base):
    """Remote configuration flags consumed by the mobile client."""

    __tablename__ = "app_config"

    key: Mapped[str] = mapped_column(String(80), primary_key=True)
    value_json: Mapped[dict] = mapped_column(JSON, default=dict)
    updated_by_user_id: Mapped[Optional[str]] = mapped_column(String(36))
    updated_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, onupdate=utcnow)


class AppActivityEvent(Base):
    """Privacy-safe, append-only mobile activity analytics."""

    __tablename__ = "app_activity_events"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    device_fingerprint: Mapped[Optional[str]] = mapped_column(String(96), index=True)
    event_type: Mapped[str] = mapped_column(String(48), nullable=False, index=True)
    screen: Mapped[Optional[str]] = mapped_column(String(80))
    duration_seconds: Mapped[Optional[int]] = mapped_column(Integer)
    metadata_json: Mapped[dict] = mapped_column(JSON, default=dict)
    client_event_id: Mapped[str] = mapped_column(String(64), nullable=False)
    occurred_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow, index=True)
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)

    __table_args__ = (
        Index("ux_app_activity_user_client_event", "user_id", "client_event_id", unique=True),
        Index("ix_app_activity_user_occurred", "user_id", "occurred_at"),
        Index("ix_app_activity_type_occurred", "event_type", "occurred_at"),
    )


class AdminAlert(Base):
    """Failure or warning notice shown in the admin notification box."""

    __tablename__ = "admin_alerts"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    category: Mapped[str] = mapped_column(String(32), nullable=False, index=True)
    severity: Mapped[str] = mapped_column(String(16), default="error", nullable=False)
    title: Mapped[str] = mapped_column(String(160), nullable=False)
    message: Mapped[str] = mapped_column(Text, default="", nullable=False)
    resource_type: Mapped[Optional[str]] = mapped_column(String(48))
    resource_id: Mapped[Optional[str]] = mapped_column(String(64))
    details: Mapped[dict] = mapped_column(JSON, default=dict)
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utcnow, index=True
    )
    read_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    read_by_user_id: Mapped[Optional[str]] = mapped_column(String(36))


class AdminDevice(Base):
    """A biometric-bound Android device enrolled by a privileged admin."""

    __tablename__ = "admin_devices"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    device_id: Mapped[str] = mapped_column(String(64), nullable=False)
    label: Mapped[str] = mapped_column(String(120), default="Android device", nullable=False)
    platform: Mapped[str] = mapped_column(String(24), default="android", nullable=False)
    public_key_pem: Mapped[Optional[str]] = mapped_column(Text)
    key_algorithm: Mapped[str] = mapped_column(String(24), default="ES256", nullable=False)
    hardware_backed: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    strongbox: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    attestation_summary: Mapped[dict] = mapped_column(JSON, default=dict)
    status: Mapped[str] = mapped_column(String(24), default="pending", index=True, nullable=False)
    enrollment_nonce: Mapped[Optional[str]] = mapped_column(String(128))
    enrollment_expires_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    approved_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    approved_by_user_id: Mapped[Optional[str]] = mapped_column(String(36))
    fcm_token: Mapped[Optional[str]] = mapped_column(String(512), index=True)
    fcm_token_updated_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    push_enabled: Mapped[bool] = mapped_column(Boolean, default=True, nullable=False)
    notify_categories: Mapped[list] = mapped_column(JSON, default=list)
    last_used_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    revoked_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    revoked_reason: Mapped[Optional[str]] = mapped_column(String(255))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utcnow, onupdate=utcnow
    )

    __table_args__ = (
        Index("ux_admin_devices_user_device", "user_id", "device_id", unique=True),
    )


class AuthSession(Base):
    """Revocable admin session with a rotating refresh token."""

    __tablename__ = "auth_sessions"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    admin_device_id: Mapped[Optional[str]] = mapped_column(
        ForeignKey("admin_devices.id", ondelete="SET NULL"), index=True
    )
    refresh_jti: Mapped[str] = mapped_column(String(64), nullable=False)
    refresh_token_hash: Mapped[str] = mapped_column(String(64), nullable=False, index=True)
    ip: Mapped[Optional[str]] = mapped_column(String(64))
    user_agent: Mapped[Optional[str]] = mapped_column(String(255))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    last_used_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    idle_expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    absolute_expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False)
    revoked_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), index=True)
    revoked_reason: Mapped[Optional[str]] = mapped_column(String(64))


class AdminMfaCredential(Base):
    __tablename__ = "admin_mfa_credentials"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), unique=True, index=True, nullable=False
    )
    totp_secret_encrypted: Mapped[str] = mapped_column(Text, nullable=False)
    is_confirmed: Mapped[bool] = mapped_column(Boolean, default=False, nullable=False)
    confirmed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    last_used_step: Mapped[Optional[str]] = mapped_column(String(32))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utcnow, onupdate=utcnow
    )


class AdminRecoveryCode(Base):
    __tablename__ = "admin_recovery_codes"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    code_hash: Mapped[str] = mapped_column(String(64), unique=True, index=True, nullable=False)
    used_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class StepUpChallenge(Base):
    __tablename__ = "step_up_challenges"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    user_id: Mapped[str] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    session_id: Mapped[str] = mapped_column(
        ForeignKey("auth_sessions.id", ondelete="CASCADE"), index=True, nullable=False
    )
    admin_device_id: Mapped[str] = mapped_column(
        ForeignKey("admin_devices.id", ondelete="CASCADE"), index=True, nullable=False
    )
    action: Mapped[str] = mapped_column(String(80), nullable=False, index=True)
    target: Mapped[str] = mapped_column(String(128), default="", nullable=False)
    body_hash: Mapped[str] = mapped_column(String(64), nullable=False)
    nonce: Mapped[str] = mapped_column(String(64), nullable=False)
    expires_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), nullable=False, index=True)
    consumed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)


class AdminPushOutbox(Base):
    """One transactional outbox row per alert and target admin."""

    __tablename__ = "admin_push_outbox"

    id: Mapped[str] = mapped_column(String(36), primary_key=True, default=new_uuid)
    alert_id: Mapped[str] = mapped_column(
        ForeignKey("admin_alerts.id", ondelete="CASCADE"), index=True, nullable=False
    )
    admin_user_id: Mapped[str] = mapped_column(
        ForeignKey("users.id", ondelete="CASCADE"), index=True, nullable=False
    )
    payload: Mapped[dict] = mapped_column(JSON, default=dict)
    status: Mapped[str] = mapped_column(
        String(16), default="pending", index=True, nullable=False
    )
    attempts: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    last_error: Mapped[Optional[str]] = mapped_column(String(255))
    next_attempt_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True), index=True)
    processed_at: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    created_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utcnow, index=True
    )


class AuthThrottle(Base):
    """DB-backed failure counter and lockout for privileged auth flows."""

    __tablename__ = "auth_throttles"

    key: Mapped[str] = mapped_column(String(160), primary_key=True)
    failures: Mapped[int] = mapped_column(Integer, default=0, nullable=False)
    window_started_at: Mapped[datetime] = mapped_column(DateTime(timezone=True), default=utcnow)
    locked_until: Mapped[Optional[datetime]] = mapped_column(DateTime(timezone=True))
    updated_at: Mapped[datetime] = mapped_column(
        DateTime(timezone=True), default=utcnow, onupdate=utcnow
    )
