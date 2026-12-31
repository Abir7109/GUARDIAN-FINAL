"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import {
  BatteryMedium,
  CheckCircle2,
  ChevronRight,
  FileText,
  Lock,
  Map as MapIcon,
  MapPin,
  PhoneCall,
  PowerOff,
  Radio,
  RefreshCw,
  ShieldAlert,
  Siren,
  Smartphone,
  Sparkles,
  Unlock,
  User,
} from "lucide-react";
import { apiFetch } from "@/lib/api";
import type {
  EmergencyBriefResponse,
  EmergencyContactCallIntentResponse,
} from "@/lib/api";
import {
  commandDeliveryNotice,
  elapsedLabel,
  formatDateTime,
  humanize,
  locationAgeLabel,
  severityTone,
  type CommandName,
  type CriticalItem,
} from "@/lib/admin-ui";
import { Badge, Drawer, EmptyState, Spinner } from "@/components/admin/ui";

function itemIcon(item: CriticalItem) {
    if (item.kind === "lockdown") return Lock;
    if (item.kind === "shutdown") return PowerOff;
    return ShieldAlert;
}

export default function EmergencyDrawer({
  open,
  onClose,
  items,
  token,
  isAdmin,
  pollMinutes,
  onOpenCaseFile,
  onOpenIncident,
  onOpenGuard,
  onOpenMap,
  onSendCommand,
}: {
  open: boolean;
  onClose: () => void;
  items: CriticalItem[];
  token: string;
  isAdmin: boolean;
  pollMinutes?: number | null;
  onOpenCaseFile: (incidentId: string) => void;
  onOpenIncident: (incidentId: string) => void;
  onOpenGuard: (deviceId: string) => void;
  onOpenMap: () => void;
  onSendCommand: (deviceId: string, command: CommandName) => void;
}) {
  const [selectedKey, setSelectedKey] = useState("");
  const [brief, setBrief] = useState<EmergencyBriefResponse | null>(null);
  const [briefBusy, setBriefBusy] = useState(false);
  const [briefError, setBriefError] = useState("");
  const [contact, setContact] = useState<EmergencyContactCallIntentResponse | null>(null);
  const [contactBusy, setContactBusy] = useState(false);
  const [contactError, setContactError] = useState("");
  const briefSeqRef = useRef(0);
  const contactSeqRef = useRef(0);

  const selected = useMemo(
    () => items.find((item) => item.key === selectedKey) ?? items[0] ?? null,
    [items, selectedKey]
  );

  useEffect(() => {
    if (!open) return;
    if (!items.some((item) => item.key === selectedKey)) {
      setSelectedKey(items[0]?.key || "");
    }
  }, [open, items, selectedKey]);

  useEffect(() => {
    briefSeqRef.current += 1;
    contactSeqRef.current += 1;
    setBrief(null);
    setBriefBusy(false);
    setBriefError("");
    setContact(null);
    setContactBusy(false);
    setContactError("");
  }, [selected?.key]);

  useEffect(() => {
    if (open) return;
    briefSeqRef.current += 1;
    contactSeqRef.current += 1;
    setBrief(null);
    setBriefBusy(false);
    setBriefError("");
    setContact(null);
    setContactBusy(false);
    setContactError("");
  }, [open]);

  const loadBrief = async () => {
    if (!selected?.incidentId || briefBusy) return;
    const incidentId = selected.incidentId;
    const seq = ++briefSeqRef.current;
    setBriefBusy(true);
    setBriefError("");
    try {
      const response = await apiFetch<EmergencyBriefResponse>(
        `/admin/ai/emergency-brief?incident_id=${encodeURIComponent(incidentId)}`,
        {},
        token
      );
      if (seq === briefSeqRef.current) setBrief(response);
    } catch (err) {
      if (seq === briefSeqRef.current) {
        setBriefError(err instanceof Error ? err.message : "Could not load the AI brief.");
      }
    } finally {
      if (seq === briefSeqRef.current) setBriefBusy(false);
    }
  };

  const revealContact = async () => {
    if (!selected || !isAdmin || contactBusy) return;
    const path = selected.incidentId
      ? `/admin/incidents/${encodeURIComponent(selected.incidentId)}/emergency-contact/call-intent`
      : `/admin/guard/devices/${encodeURIComponent(selected.deviceId)}/emergency-contact/call-intent`;
    const seq = ++contactSeqRef.current;
    setContactBusy(true);
    setContactError("");
    try {
      const response = await apiFetch<EmergencyContactCallIntentResponse>(path, { method: "POST" }, token);
      if (seq === contactSeqRef.current) setContact(response);
    } catch (err) {
      if (seq === contactSeqRef.current) {
        setContactError(err instanceof Error ? err.message : "Could not reveal the emergency contact.");
      }
    } finally {
      if (seq === contactSeqRef.current) setContactBusy(false);
    }
  };

  return (
    <Drawer
      open={open}
      onClose={onClose}
      title="Emergency response"
      description={
        items.length > 0
          ? `${items.length} active critical ${items.length === 1 ? "item" : "items"} requiring operator review.`
          : "No active critical items."
      }
      width="max-w-3xl"
      footer={
        selected ? (
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="text-xs text-muted">
              Every action is audited.{" "}
              {selected.kind === "lockdown"
                ? "Release only after confirming the owner is safe."
                : "Confirm the situation before changing device state."}
            </p>
            <div className="flex flex-wrap gap-2">
              {selected.incidentId && (
                <button
                  type="button"
                  className="btn-ghost"
                  onClick={() => {
                    onOpenIncident(selected.incidentId as string);
                    onClose();
                  }}
                >
                  <FileText className="h-4 w-4" />
                  Incident
                </button>
              )}
              <button
                type="button"
                className="btn-ghost"
                onClick={() => {
                  onOpenGuard(selected.deviceId);
                  onClose();
                }}
              >
                <Smartphone className="h-4 w-4" />
                Fleet
              </button>
              <button
                type="button"
                className="btn-ghost"
                onClick={() => {
                  onOpenMap();
                  onClose();
                }}
              >
                <MapIcon className="h-4 w-4" />
                Live map
              </button>
            </div>
          </div>
        ) : undefined
      }
    >
      {!selected ? (
        <EmptyState
          icon={<CheckCircle2 className="h-5 w-5" />}
          title="No active emergencies"
          description="Live emergencies and persisted device lockdowns will appear here immediately."
        />
      ) : (
        <div className="space-y-4">
          {items.length > 1 && (
            <div className="flex gap-2 overflow-x-auto pb-1 no-scrollbar" aria-label="Critical items">
              {items.map((item) => {
                const Icon = itemIcon(item);
                const active = item.key === selected.key;
                return (
                  <button
                    key={item.key}
                    type="button"
                    onClick={() => setSelectedKey(item.key)}
                    className={
                      active
                        ? "flex min-w-[13rem] items-center gap-2 rounded-xl border border-danger/35 bg-danger-soft px-3 py-2 text-left text-xs font-semibold text-danger-fg"
                        : "flex min-w-[13rem] items-center gap-2 rounded-xl border border-line bg-surface px-3 py-2 text-left text-xs text-muted transition hover:border-danger/25 hover:bg-subtle"
                    }
                  >
                    <Icon className="h-4 w-4 shrink-0" />
                    <span className="min-w-0">
                      <span className="block truncate">{item.deviceLabel}</span>
                      <span className="block truncate font-normal opacity-80">
                        {item.kind === "lockdown"
                          ? "Lockdown active"
                          : item.kind === "shutdown"
                            ? "Switched off while Guard was ON"
                            : item.title}
                      </span>
                    </span>
                  </button>
                );
              })}
            </div>
          )}

          <div className="rounded-xl border border-danger/30 bg-danger-soft/60 p-4">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div className="flex min-w-0 items-start gap-3">
                <span className="grid h-10 w-10 shrink-0 place-items-center rounded-xl bg-danger/12 text-danger-fg">
                  {selected.kind === "lockdown" ? (
                    <Lock className="h-5 w-5" />
                  ) : selected.kind === "shutdown" ? (
                    <PowerOff className="h-5 w-5" />
                  ) : (
                    <ShieldAlert className="h-5 w-5" />
                  )}
                </span>
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-2">
                    <h3 className="text-base font-semibold text-danger-fg">{selected.title}</h3>
                    <Badge className="border-danger/25 bg-surface/70 text-danger-fg">Critical</Badge>
                  </div>
                  <p className="mt-1 text-sm text-ink">
                    {selected.deviceLabel} — {selected.ownerLabel}
                  </p>
                  <p className="mt-1 text-xs text-muted">
                    {humanize(selected.category)} • active {elapsedLabel(selected.occurredAt)}
                  </p>
                </div>
              </div>
              <span className="text-xs font-medium text-danger-fg">
                {selected.kind === "emergency"
                  ? "Live emergency"
                  : selected.kind === "shutdown"
                    ? "Forced power-off"
                    : "Persisted lockdown"}
              </span>
            </div>
            <p className="mt-3 whitespace-pre-wrap text-sm leading-6 text-ink">{selected.note}</p>
            <div className="mt-3 flex flex-wrap gap-2 text-xs text-muted">
              <span className="inline-flex items-center gap-1.5 rounded-lg border border-line bg-surface/70 px-2 py-1">
                <User className="h-3.5 w-3.5" />
                {selected.ownerLabel}
              </span>
              {selected.device?.battery_percent != null && (
                <span className="inline-flex items-center gap-1.5 rounded-lg border border-line bg-surface/70 px-2 py-1">
                  <BatteryMedium className="h-3.5 w-3.5" />
                  {selected.device.battery_percent}% battery
                </span>
              )}
              {selected.device?.network_type && (
                <span className="inline-flex items-center gap-1.5 rounded-lg border border-line bg-surface/70 px-2 py-1">
                  <Radio className="h-3.5 w-3.5" />
                  {selected.device.network_type}
                </span>
              )}
              {selected.device && (
                <span className="inline-flex items-center gap-1.5 rounded-lg border border-line bg-surface/70 px-2 py-1">
                  <MapPin className="h-3.5 w-3.5" />
                  Location {locationAgeLabel(selected.device.location_age_seconds)}
                </span>
              )}
            </div>
          </div>

          <div className="panel-soft p-4">
            <p className="text-sm font-semibold text-ink">Immediate actions</p>
            <p className="mt-0.5 text-xs leading-5 text-muted">
              {commandDeliveryNotice(pollMinutes)} Each action opens a review step before it is queued.
            </p>
            <div className="mt-3 grid gap-2 sm:grid-cols-2">
              {isAdmin ? (
                <>
                  {selected.device?.lockdown_active ? (
                    <button
                      type="button"
                      className="btn-danger justify-start"
                      onClick={() => onSendCommand(selected.deviceId, "end_lockdown")}
                    >
                      <Unlock className="h-4 w-4" />
                      Release lockdown
                      <ChevronRight className="ml-auto h-4 w-4" />
                    </button>
                  ) : (
                    <button
                      type="button"
                      className="btn-danger justify-start"
                      onClick={() => onSendCommand(selected.deviceId, "engage_lockdown")}
                    >
                      <Lock className="h-4 w-4" />
                      Engage lockdown
                      <ChevronRight className="ml-auto h-4 w-4" />
                    </button>
                  )}
                  <button
                    type="button"
                    className="btn-secondary justify-start"
                    onClick={() => onSendCommand(selected.deviceId, "stop_siren")}
                  >
                    <Siren className="h-4 w-4" />
                    Stop siren
                    <ChevronRight className="ml-auto h-4 w-4" />
                  </button>
                  <button
                    type="button"
                    className="btn-soft justify-start"
                    onClick={() => onSendCommand(selected.deviceId, "request_location_ping")}
                  >
                    <MapPin className="h-4 w-4" />
                    Location ping
                    <ChevronRight className="ml-auto h-4 w-4" />
                  </button>
                  <button
                    type="button"
                    className="btn-soft justify-start"
                    onClick={() => onSendCommand(selected.deviceId, "request_checkin")}
                  >
                    <CheckCircle2 className="h-4 w-4" />
                    Request check-in
                    <ChevronRight className="ml-auto h-4 w-4" />
                  </button>
                  <button
                    type="button"
                    className="btn-soft justify-start sm:col-span-2"
                    onClick={() => onSendCommand(selected.deviceId, "sync_now")}
                  >
                    <RefreshCw className="h-4 w-4" />
                    Request immediate sync
                    <ChevronRight className="ml-auto h-4 w-4" />
                  </button>
                </>
              ) : (
                <button
                  type="button"
                  className="btn-soft justify-start sm:col-span-2"
                  onClick={() => onSendCommand(selected.deviceId, "request_checkin")}
                >
                  <CheckCircle2 className="h-4 w-4" />
                  Request check-in
                  <ChevronRight className="ml-auto h-4 w-4" />
                </button>
              )}
            </div>
            {!isAdmin && (
              <p className="mt-2 text-xs leading-5 text-muted">
                Administrator access is required for lockdown, siren, location ping, and sync controls.
              </p>
            )}
            {selected.incidentId && (
              <button
                type="button"
                className="btn-soft mt-2 w-full justify-start"
                onClick={() => {
                  onOpenCaseFile(selected.incidentId as string);
                  onClose();
                }}
              >
                <FileText className="h-4 w-4" />
                {selected.caseFileStatus ? `Open case file · ${humanize(selected.caseFileStatus)}` : "Open case file"}
                <ChevronRight className="ml-auto h-4 w-4" />
              </button>
            )}
          </div>

          <div className="panel-soft p-4">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <p className="text-sm font-semibold text-ink">Emergency contact</p>
                <p className="mt-0.5 text-xs leading-5 text-muted">
                  {selected.emergencyContact
                    ? `${selected.emergencyContact.name} — ${selected.emergencyContact.relationship_label} — ${selected.emergencyContact.phone_masked}`
                    : "No emergency contact is attached to the live emergency snapshot."}
                </p>
              </div>
              {isAdmin && (
                <button
                  type="button"
                  className="btn-ghost"
                  onClick={revealContact}
                  disabled={contactBusy}
                  title="Record a call intent and reveal the masked contact"
                >
                  {contactBusy ? <Spinner /> : <PhoneCall className="h-4 w-4" />}
                  Reveal contact
                </button>
              )}
            </div>
            {contact && (
              <div className="mt-3 rounded-lg border border-line bg-surface px-3 py-2 text-xs text-ink">
                <p className="font-semibold">
                  {contact.name} · {contact.phone_e164}
                </p>
                <p className="mt-1 text-muted">
                  Language {contact.preferred_language.toUpperCase()} · alert {contact.alert_status || "not started"} ·{" "}
                  {contact.audit_recorded ? "call intent recorded in audit log" : "audit pending"}
                </p>
              </div>
            )}
            {contactError && <p className="mt-2 text-xs text-danger-fg">{contactError}</p>}
          </div>

          <div className="panel-soft p-4">
            <div className="flex flex-wrap items-start justify-between gap-3">
              <div>
                <p className="flex items-center gap-2 text-sm font-semibold text-ink">
                  <Sparkles className="h-4 w-4 text-brand" />
                  AI emergency brief
                </p>
                <p className="mt-0.5 text-xs leading-5 text-muted">
                  Grounded summary from incident, Guard, and knowledge-base context. Never a substitute for operator
                  verification.
                </p>
              </div>
              <button type="button" className="btn-soft" onClick={loadBrief} disabled={briefBusy || !selected.incidentId}>
                {briefBusy ? <Spinner /> : <Sparkles className="h-4 w-4" />}
                {brief ? "Refresh brief" : "Load brief"}
              </button>
            </div>
            {!selected.incidentId && (
              <p className="mt-3 text-xs text-muted">A linked incident is required to generate an emergency brief.</p>
            )}
            {briefError && (
              <p className="mt-3 rounded-lg border border-danger/25 bg-danger-soft px-3 py-2 text-xs text-danger-fg">
                {briefError}. No demo content is shown.
              </p>
            )}
            {brief && (
              <div className="mt-3 space-y-3">
                <div className="flex flex-wrap items-center gap-2">
                  <Badge className={severityTone(brief.severity)}>{humanize(brief.severity)}</Badge>
                  <Badge>{humanize(brief.confidence)} confidence</Badge>
                  <Badge>{brief.grounded ? "Grounded" : "Ungrounded"}</Badge>
                  {brief.used_fallback && <Badge className={severityTone("warning")}>Fallback</Badge>}
                  <span className="text-xs text-muted">{formatDateTime(brief.generated_at)}</span>
                </div>
                <p className="text-sm leading-6 text-ink">{brief.summary}</p>
                {brief.bullets.length > 0 && (
                  <ul className="space-y-1.5">
                    {brief.bullets.map((bullet, index) => (
                      <li key={index} className="flex gap-2 text-xs leading-5 text-muted">
                        <span className="mt-1.5 h-1 w-1 shrink-0 rounded-full bg-brand" />
                        {bullet}
                      </li>
                    ))}
                  </ul>
                )}
                {brief.recommended_actions.length > 0 && (
                  <div>
                    <p className="g-label mb-1.5">Recommended actions</p>
                    <div className="space-y-1.5">
                      {brief.recommended_actions.map((action) => (
                        <div key={action.key} className="rounded-lg border border-line bg-surface px-3 py-2">
                          <div className="flex items-center justify-between gap-2">
                            <p className="text-xs font-semibold text-ink">{action.title}</p>
                            <Badge className={severityTone(action.priority)}>{humanize(action.priority)}</Badge>
                          </div>
                          <p className="mt-1 text-xs leading-5 text-muted">{action.detail}</p>
                          <p className="mt-1 text-xs text-muted">{action.timeframe}</p>
                        </div>
                      ))}
                    </div>
                  </div>
                )}
                {brief.missing_information.length > 0 && (
                  <div className="rounded-lg border border-warning/25 bg-warning-soft px-3 py-2">
                    <p className="text-xs font-semibold text-warning-fg">Missing information</p>
                    <p className="mt-1 text-xs leading-5 text-warning-fg">{brief.missing_information.join(" • ")}</p>
                  </div>
                )}
                <p className="text-xs leading-5 text-muted">{brief.disclaimer}</p>
              </div>
            )}
          </div>
        </div>
      )}
    </Drawer>
  );
}
