"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import {
  Activity,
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
  AdminGuardEvent,
  EmergencyBriefResponse,
  EmergencyContactCallIntentResponse,
  LiveMapResponse,
} from "@/lib/api";
import {
  COMMANDS,
  commandDeliveryNotice,
  deviceSeenLabel,
  elapsedLabel,
  eligibleCommands,
  formatDateTime,
  humanize,
  locationAgeLabel,
  relativeTime,
  severityTone,
  type CommandName,
  type CriticalItem,
} from "@/lib/admin-ui";
import { Badge, EmptyState, Modal, Spinner } from "@/components/admin/ui";
import LiveGuardMap, { type MapFocusRequest } from "@/components/LiveGuardMap";

const COMMAND_ORDER: Record<CommandName, number> = {
  end_lockdown: 0,
  engage_lockdown: 0,
  stop_siren: 1,
  request_location_ping: 2,
  sync_now: 3,
  request_checkin: 4,
};

function commandIcon(command: CommandName) {
  switch (command) {
    case "end_lockdown":
      return Unlock;
    case "engage_lockdown":
      return Lock;
    case "stop_siren":
      return Siren;
    case "request_location_ping":
      return MapPin;
    case "sync_now":
      return RefreshCw;
    default:
      return CheckCircle2;
  }
}

function eventTone(severity: string): string {
  if (severity === "critical") return "bg-danger";
  if (severity === "warning") return "bg-warning";
  return "bg-info";
}

function MetaChip({ icon, children }: { icon?: React.ReactNode; children: React.ReactNode }) {
  return (
    <span className="inline-flex items-center gap-1.5 rounded-lg border border-line bg-surface/70 px-2 py-1 text-xs text-muted">
      {icon}
      {children}
    </span>
  );
}

export default function LockdownAlertDialog({
  open,
  initialKey,
  onClose,
  items,
  liveMap,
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
  initialKey: string;
  onClose: () => void;
  items: CriticalItem[];
  liveMap: LiveMapResponse | null;
  token: string;
  isAdmin: boolean;
  pollMinutes?: number | null;
  onOpenCaseFile: (incidentId: string) => void;
  onOpenIncident: (incidentId: string) => void;
  onOpenGuard: (deviceId: string) => void;
  onOpenMap: (deviceId: string) => void;
  onSendCommand: (deviceId: string, command: CommandName) => void;
}) {
  const [selectedKey, setSelectedKey] = useState("");
  const [events, setEvents] = useState<AdminGuardEvent[]>([]);
  const [eventsBusy, setEventsBusy] = useState(false);
  const [eventsError, setEventsError] = useState("");
  const [brief, setBrief] = useState<EmergencyBriefResponse | null>(null);
  const [briefBusy, setBriefBusy] = useState(false);
  const [briefError, setBriefError] = useState("");
  const [contact, setContact] = useState<EmergencyContactCallIntentResponse | null>(null);
  const [contactBusy, setContactBusy] = useState(false);
  const [contactError, setContactError] = useState("");
  const wasOpenRef = useRef(false);
  const eventsSeqRef = useRef(0);
  const briefSeqRef = useRef(0);
  const contactSeqRef = useRef(0);

  useEffect(() => {
    if (!open) {
      wasOpenRef.current = false;
      setSelectedKey("");
      return;
    }
    if (wasOpenRef.current) return;
    wasOpenRef.current = true;
    setSelectedKey(initialKey || items[0]?.key || "");
  }, [open, initialKey, items]);

  const selected = useMemo(() => {
    const direct = items.find((item) => item.key === selectedKey);
    if (direct) return direct;
    const requested = items.find((item) => item.key === initialKey);
    return requested ?? items[0] ?? null;
  }, [items, selectedKey, initialKey]);

  useEffect(() => {
    if (!open || !selected?.deviceId || !token) {
      eventsSeqRef.current += 1;
      setEvents([]);
      setEventsBusy(false);
      setEventsError("");
      return;
    }
    const seq = ++eventsSeqRef.current;
    setEvents([]);
    setEventsBusy(true);
    setEventsError("");
    apiFetch<AdminGuardEvent[]>(
      `/admin/guard/events?device_id=${encodeURIComponent(selected.deviceId)}&limit=8`,
      {},
      token
    )
      .then((rows) => {
        if (seq === eventsSeqRef.current) setEvents(rows);
      })
      .catch((err) => {
        if (seq === eventsSeqRef.current) {
          setEventsError(err instanceof Error ? err.message : "Could not load device activity.");
        }
      })
      .finally(() => {
        if (seq === eventsSeqRef.current) setEventsBusy(false);
      });
  }, [open, selected?.deviceId, token]);

  useEffect(() => {
    briefSeqRef.current += 1;
    contactSeqRef.current += 1;
    setBrief(null);
    setBriefBusy(false);
    setBriefError("");
    setContact(null);
    setContactBusy(false);
    setContactError("");
  }, [open, selected?.key]);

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
      const response = await apiFetch<EmergencyContactCallIntentResponse>(
        path,
        { method: "POST" },
        token
      );
      if (seq === contactSeqRef.current) setContact(response);
    } catch (err) {
      if (seq === contactSeqRef.current) {
        setContactError(
          err instanceof Error ? err.message : "Could not reveal the emergency contact."
        );
      }
    } finally {
      if (seq === contactSeqRef.current) setContactBusy(false);
    }
  };

  const selectedEmergency = useMemo(
    () =>
      selected?.incidentId
        ? liveMap?.emergencies.find((item) => item.incident_id === selected.incidentId) ?? null
        : null,
    [liveMap, selected?.incidentId]
  );
  const selectedMapDevice = useMemo(
    () =>
      selected
        ? liveMap?.devices.find((device) => device.id === selected.deviceId) ?? null
        : null,
    [liveMap, selected?.deviceId]
  );

  const emergencyContact =
    selected?.emergencyContact ?? selected?.device?.emergency_contact ?? null;
  const latitude =
    selectedMapDevice?.latitude ??
    selected?.device?.last_latitude ??
    selectedEmergency?.latitude ??
    null;
  const longitude =
    selectedMapDevice?.longitude ??
    selected?.device?.last_longitude ??
    selectedEmergency?.longitude ??
    null;
  const accuracy =
    selectedMapDevice?.accuracy_meters ?? selected?.device?.last_location_accuracy ?? null;
  const locationAge =
    selectedMapDevice?.location_age_seconds ?? selected?.device?.location_age_seconds ?? null;
  const locationSource =
    selectedMapDevice?.location_source ?? selected?.device?.last_location_source ?? null;
  const lastLocationAt =
    selectedMapDevice?.last_location_at ?? selected?.device?.last_location_at ?? null;
  const hasMapLocation = latitude != null && longitude != null;
  const isLockdown = selected
    ? selected.kind === "lockdown" ||
      Boolean(selected.device?.lockdown_active) ||
      selected.category.includes("lockdown")
    : false;
  const allowedCommands = selected
    ? [...eligibleCommands(isAdmin, selected.device ?? null)].sort(
        (a, b) => COMMAND_ORDER[a] - COMMAND_ORDER[b]
      )
    : [];
  const mapDevices = liveMap?.devices ?? [];
  const mapEmergencies = liveMap?.emergencies ?? [];
  const focusRequest: MapFocusRequest | null = selected
    ? { deviceId: selected.deviceId, nonce: 0 }
    : null;
  const protections = selected?.device
    ? [
        { label: "Accessibility", on: selected.device.accessibility_enabled },
        { label: "Device admin", on: selected.device.device_admin },
        { label: "Secure lock", on: selected.device.secure_lock },
        { label: "Overlay", on: selected.device.overlay_enabled },
        { label: "Notifications", on: selected.device.notification_listener },
        { label: "Service", on: selected.device.protection_service_running },
      ]
    : [];

  const dialogTitle = !selected
    ? "Security alert resolved"
    : selected.kind === "shutdown"
      ? "Device switched off while Guard was ON"
      : isLockdown
        ? "Security lockdown triggered"
        : "Guard emergency triggered";

  return (
    <Modal
      open={open}
      onClose={onClose}
      title={dialogTitle}
      description={
        selected
          ? `${selected.deviceLabel} — ${selected.ownerLabel}`
          : "No active critical items require review."
      }
      width="max-w-5xl"
      footer={
        <div className="flex flex-wrap items-center justify-between gap-2">
          <p className="text-xs text-muted">
            Every action is audited.{" "}
            {selected && isLockdown
              ? "Release only after confirming the owner is safe."
              : "Confirm the situation before changing device state."}
          </p>
          <button type="button" className="btn-ghost" onClick={onClose}>
            Close
          </button>
        </div>
      }
    >
      {!selected ? (
        <EmptyState
          icon={<CheckCircle2 className="h-5 w-5" />}
          title="No active critical items"
          description="This alert was resolved or cleared. New lockdowns and Guard emergencies open a popup automatically."
        />
      ) : (
        <div className="space-y-4">
          {items.length > 1 && (
            <div className="flex gap-2 overflow-x-auto pb-1 no-scrollbar" aria-label="Critical items">
              {items.map((item) => {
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
                    {item.kind === "lockdown" ? (
                      <Lock className="h-4 w-4 shrink-0" />
                    ) : item.kind === "shutdown" ? (
                      <PowerOff className="h-4 w-4 shrink-0" />
                    ) : (
                      <ShieldAlert className="h-4 w-4 shrink-0" />
                    )}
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
                <span className="grid h-11 w-11 shrink-0 place-items-center rounded-xl bg-danger/12 text-danger-fg">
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
                    <h3 className="text-lg font-semibold text-danger-fg">{selected.title}</h3>
                    <Badge className="border-danger/25 bg-surface/70 text-danger-fg">Critical</Badge>
                  </div>
                  <p className="mt-1 text-sm text-ink">
                    {selected.deviceLabel} — {selected.ownerLabel}
                  </p>
                  <p className="mt-1 text-xs text-muted">
                    {humanize(selected.category)} • triggered {formatDateTime(selected.occurredAt)} •{" "}
                    {elapsedLabel(selected.occurredAt)} elapsed
                  </p>
                </div>
              </div>
              <div className="flex flex-col items-end gap-1 text-right">
                <span className="text-xs font-semibold text-danger-fg">
                  {selected.kind === "emergency"
                    ? "Live emergency"
                    : selected.kind === "shutdown"
                      ? "Forced power-off"
                      : "Persisted lockdown"}
                </span>
                {selectedEmergency?.source && (
                  <span className="text-xs text-muted">
                    Source {humanize(selectedEmergency.source)}
                  </span>
                )}
              </div>
            </div>
            <p className="mt-3 whitespace-pre-wrap text-sm leading-6 text-ink">{selected.note}</p>
            <div className="mt-3 flex flex-wrap gap-1.5">
              <MetaChip icon={<User className="h-3.5 w-3.5" />}>{selected.ownerLabel}</MetaChip>
              {selected.device?.battery_percent != null && (
                <MetaChip icon={<BatteryMedium className="h-3.5 w-3.5" />}>
                  {selected.device.battery_percent}% battery
                </MetaChip>
              )}
              {selected.device?.network_type && (
                <MetaChip icon={<Radio className="h-3.5 w-3.5" />}>
                  {selected.device.network_type}
                </MetaChip>
              )}
              <MetaChip icon={<Smartphone className="h-3.5 w-3.5" />}>
                {selected.device?.online ? "Online" : "Offline"} ·{" "}
                {deviceSeenLabel(selected.device)}
              </MetaChip>
              <MetaChip>
                {selected.device?.lockdown_active || selected.kind === "lockdown"
                  ? "Lockdown active"
                  : "Lockdown not active"}
              </MetaChip>
            </div>
          </div>

          <div className="grid gap-4 xl:grid-cols-2">
            <div className="space-y-4">
              <section className="panel-soft p-4">
                <div className="flex items-center justify-between gap-2">
                  <p className="text-sm font-semibold text-ink">What happened</p>
                  <Badge className={severityTone(selected.severity)}>
                    {humanize(selected.severity)}
                  </Badge>
                </div>
                <p className="mt-0.5 text-xs leading-5 text-muted">
                  Trigger metadata and latest reported device state.
                </p>
                <dl className="mt-3 grid gap-x-4 gap-y-3 text-xs sm:grid-cols-2">
                  <div>
                    <dt className="g-label">Occurred</dt>
                    <dd className="mt-0.5 text-sm text-ink">
                      {formatDateTime(selected.occurredAt)}
                    </dd>
                    <dd className="text-muted">{elapsedLabel(selected.occurredAt)} elapsed</dd>
                  </div>
                  <div>
                    <dt className="g-label">Status</dt>
                    <dd className="mt-0.5 text-sm text-ink">{humanize(selected.status)}</dd>
                    {selected.incidentId && (
                      <dd className="truncate text-muted" title={selected.incidentId}>
                        Incident {selected.incidentId.slice(0, 12)}
                      </dd>
                    )}
                  </div>
                  <div>
                    <dt className="g-label">Trigger source</dt>
                    <dd className="mt-0.5 text-sm text-ink">
                      {selectedEmergency?.source
                        ? humanize(selectedEmergency.source)
                        : selected.kind === "lockdown"
                          ? "Device heartbeat (persisted lockdown)"
                          : selected.kind === "shutdown"
                            ? selected.eventType === "shutdown_alert"
                              ? "Device shutdown broadcast"
                              : "Backend presence watch (forced power-off)"
                            : "Guard telemetry"}
                    </dd>
                  </div>
                  <div>
                    <dt className="g-label">Case file</dt>
                    <dd className="mt-0.5 text-sm text-ink">
                      {selected.caseFileStatus ? humanize(selected.caseFileStatus) : "Not started"}
                    </dd>
                  </div>
                </dl>

                <div className="mt-4 border-t border-line pt-3">
                  <p className="g-label">Device state</p>
                  <div className="mt-2 flex flex-wrap gap-1.5">
                    {selected.device ? (
                      <>
                        <MetaChip>{selected.device.armed ? "Armed" : "Disarmed"}</MetaChip>
                        <MetaChip>{selected.device.lockdown_active ? "Lockdown on" : "Lockdown off"}</MetaChip>
                        {selected.device.sim_state && (
                          <MetaChip>SIM {humanize(selected.device.sim_state)}</MetaChip>
                        )}
                        {selected.device.network_type && (
                          <MetaChip>Network {selected.device.network_type}</MetaChip>
                        )}
                        {selected.device.app_version && (
                          <MetaChip>App {selected.device.app_version}</MetaChip>
                        )}
                        {selected.device.battery_percent != null && (
                          <MetaChip>Battery {selected.device.battery_percent}%</MetaChip>
                        )}
                      </>
                    ) : (
                      <span className="text-xs text-muted">No Guard device record is attached.</span>
                    )}
                  </div>
                </div>

                {protections.length > 0 && (
                  <div className="mt-4 border-t border-line pt-3">
                    <p className="g-label">Device protections</p>
                    <div className="mt-2 flex flex-wrap gap-1.5">
                      {protections.map((protection) => (
                        <span
                          key={protection.label}
                          className={`inline-flex items-center gap-1.5 rounded-lg border px-2 py-1 text-xs ${
                            protection.on
                              ? "border-success/25 bg-success-soft text-success-fg"
                              : "border-line bg-subtle text-muted"
                          }`}
                        >
                          <span
                            className={`h-1.5 w-1.5 rounded-full ${
                              protection.on ? "bg-success" : "bg-muted"
                            }`}
                          />
                          {protection.label}
                        </span>
                      ))}
                    </div>
                  </div>
                )}

                <div className="mt-4 border-t border-line pt-3">
                  <div className="flex flex-wrap items-start justify-between gap-2">
                    <div className="min-w-0">
                      <p className="g-label">Emergency contact</p>
                      <p className="mt-1 text-sm text-ink">
                        {emergencyContact
                          ? `${emergencyContact.name} — ${emergencyContact.relationship_label} — ${emergencyContact.phone_masked}`
                          : "No consented emergency contact on file."}
                      </p>
                    </div>
                    {isAdmin && (
                      <button
                        type="button"
                        className="btn-ghost h-8 px-2 text-xs"
                        onClick={revealContact}
                        disabled={contactBusy}
                        title="Record a call intent and reveal the masked contact"
                      >
                        {contactBusy ? <Spinner /> : <PhoneCall className="h-3.5 w-3.5" />}
                        Reveal contact
                      </button>
                    )}
                  </div>
                  {contact && (
                    <div className="mt-2 rounded-lg border border-line bg-surface px-3 py-2 text-xs text-ink">
                      <p className="font-semibold">
                        {contact.name} · {contact.phone_e164}
                      </p>
                      <p className="mt-1 text-muted">
                        Language {contact.preferred_language.toUpperCase()} · alert{" "}
                        {contact.alert_status || "not started"} ·{" "}
                        {contact.audit_recorded
                          ? "call intent recorded in audit log"
                          : "audit pending"}
                      </p>
                    </div>
                  )}
                  {contactError && <p className="mt-2 text-xs text-danger-fg">{contactError}</p>}
                </div>
              </section>

              <section className="panel-soft p-4">
                <p className="text-sm font-semibold text-ink">Admin actions</p>
                <p className="mt-0.5 text-xs leading-5 text-muted">
                  {commandDeliveryNotice(pollMinutes)} Each action opens a review step before it is
                  queued.
                </p>
                <div className="mt-3 grid gap-2 sm:grid-cols-2">
                  {allowedCommands.map((name, index) => {
                    const meta = COMMANDS[name];
                    const Icon = commandIcon(name);
                    const buttonClass =
                      name === "end_lockdown" || name === "engage_lockdown"
                        ? "btn-danger justify-start"
                        : name === "stop_siren"
                          ? "btn-secondary justify-start"
                          : "btn-soft justify-start";
                    const spanClass =
                      allowedCommands.length > 1 &&
                      allowedCommands.length % 2 === 1 &&
                      index === allowedCommands.length - 1
                        ? "sm:col-span-2"
                        : "";
                    return (
                      <button
                        key={name}
                        type="button"
                        className={`${buttonClass} ${spanClass}`}
                        onClick={() => {
                          onSendCommand(selected.deviceId, name);
                          onClose();
                        }}
                      >
                        <Icon className="h-4 w-4" />
                        {meta.label}
                        <ChevronRight className="ml-auto h-4 w-4" />
                      </button>
                    );
                  })}
                </div>
                {isAdmin ? (
                  <p className="mt-2 text-xs leading-5 text-muted">
                    Commands are audited. Confirm the owner is safe before releasing a lockdown.
                  </p>
                ) : (
                  <p className="mt-2 text-xs leading-5 text-muted">
                    Administrator access is required for lockdown, siren, location ping, and sync
                    controls.
                  </p>
                )}
                {selected.incidentId && (
                  <button
                    type="button"
                    className="btn-soft mt-2 w-full justify-start"
                    onClick={() => {
                      onOpenIncident(selected.incidentId as string);
                      onClose();
                    }}
                  >
                    <FileText className="h-4 w-4" />
                    Open incident
                    <ChevronRight className="ml-auto h-4 w-4" />
                  </button>
                )}
              </section>

              <section className="panel-soft p-4">
                <div className="flex flex-wrap items-start justify-between gap-3">
                  <div>
                    <p className="flex items-center gap-2 text-sm font-semibold text-ink">
                      <Sparkles className="h-4 w-4 text-brand" />
                      AI emergency brief
                    </p>
                    <p className="mt-0.5 text-xs leading-5 text-muted">
                      Grounded summary from incident, Guard, and knowledge-base context. Never a
                      substitute for operator verification.
                    </p>
                  </div>
                  <button
                    type="button"
                    className="btn-soft h-8 px-2 text-xs"
                    onClick={loadBrief}
                    disabled={briefBusy || !selected.incidentId}
                  >
                    {briefBusy ? <Spinner /> : <Sparkles className="h-3.5 w-3.5" />}
                    {brief ? "Refresh brief" : "Load brief"}
                  </button>
                </div>
                {!selected.incidentId && (
                  <p className="mt-2 text-xs text-muted">
                    A linked incident is required to generate an emergency brief.
                  </p>
                )}
                {briefError && (
                  <p className="mt-2 rounded-lg border border-danger/25 bg-danger-soft px-3 py-2 text-xs text-danger-fg">
                    {briefError}. No demo content is shown.
                  </p>
                )}
                {brief && (
                  <div className="mt-3 space-y-3">
                    <div className="flex flex-wrap items-center gap-2">
                      <Badge className={severityTone(brief.severity)}>
                        {humanize(brief.severity)}
                      </Badge>
                      <Badge>{humanize(brief.confidence)} confidence</Badge>
                      <Badge>{brief.grounded ? "Grounded" : "Ungrounded"}</Badge>
                      {brief.used_fallback && (
                        <Badge className={severityTone("warning")}>Fallback</Badge>
                      )}
                      <span className="text-xs text-muted">
                        {formatDateTime(brief.generated_at)}
                      </span>
                    </div>
                    <p className="text-sm leading-6 text-ink">{brief.summary}</p>
                    {brief.bullets.length > 0 && (
                      <ul className="space-y-1.5">
                        {brief.bullets.map((bullet, index) => (
                          <li
                            key={index}
                            className="flex gap-2 text-xs leading-5 text-muted"
                          >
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
                            <div
                              key={action.key}
                              className="rounded-lg border border-line bg-surface px-3 py-2"
                            >
                              <div className="flex items-center justify-between gap-2">
                                <p className="text-xs font-semibold text-ink">{action.title}</p>
                                <Badge className={severityTone(action.priority)}>
                                  {humanize(action.priority)}
                                </Badge>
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
                        <p className="mt-1 text-xs leading-5 text-warning-fg">
                          {brief.missing_information.join(" • ")}
                        </p>
                      </div>
                    )}
                    <p className="text-xs leading-5 text-muted">{brief.disclaimer}</p>
                  </div>
                )}
              </section>
            </div>

            <div className="space-y-4">
              {selected.photoUrl && (
                <section className="panel-soft p-3">
                  <div className="mb-2 px-1">
                    <p className="flex items-center gap-2 text-sm font-semibold text-ink">
                      <PowerOff className="h-4 w-4 text-danger-fg" />
                      Intruder photo
                    </p>
                    <p className="mt-0.5 text-xs leading-5 text-muted">
                      Latest capture from the device
                      {selected.photoCapturedAt
                        ? ` • captured ${formatDateTime(selected.photoCapturedAt)}`
                        : ""}
                      .
                    </p>
                  </div>
                  {/* eslint-disable-next-line @next/next/no-img-element */}
                  <img
                    src={selected.photoUrl}
                    alt="Latest intruder photo captured by the device"
                    className="max-h-96 w-full rounded-xl border border-line bg-black/5 object-contain"
                  />
                </section>
              )}
              <section className="panel-soft p-3">
                <div className="mb-2 flex flex-wrap items-start justify-between gap-2 px-1">
                  <div>
                    <p className="text-sm font-semibold text-ink">Where it happened</p>
                    <p className="mt-0.5 text-xs leading-5 text-muted">
                      Live device location from consented telemetry. Scroll to zoom and drag to pan.
                    </p>
                  </div>
                  {hasMapLocation && (
                    <span className="inline-flex items-center gap-1 text-xs text-muted">
                      <MapPin className="h-3.5 w-3.5" />
                      Location {locationAgeLabel(locationAge)}
                    </span>
                  )}
                </div>
                <LiveGuardMap
                  compact
                  devices={mapDevices}
                  emergencies={mapEmergencies}
                  onOpenCaseFile={onOpenCaseFile}
                  focusRequest={focusRequest}
                />
                <div className="mt-2 px-1 text-xs leading-5 text-muted">
                  {hasMapLocation ? (
                    <>
                      Coordinates{" "}
                      <span className="font-mono text-ink">
                        {(latitude as number).toFixed(5)}, {(longitude as number).toFixed(5)}
                      </span>
                      {accuracy != null ? ` • ±${Math.round(accuracy)}m` : ""}
                      {locationSource ? ` • ${humanize(locationSource)}` : ""}
                      {lastLocationAt ? ` • updated ${formatDateTime(lastLocationAt)}` : ""}
                    </>
                  ) : (
                    "No shared location is available for this device yet. Location is consent-based and arrives with the next armed telemetry or location ping."
                  )}
                </div>
                <div className="mt-2 flex flex-wrap gap-2 px-1">
                  <button
                    type="button"
                    className="btn-soft h-8 px-2 text-xs"
                    onClick={() => {
                      onOpenMap(selected.deviceId);
                      onClose();
                    }}
                  >
                    <MapIcon className="h-3.5 w-3.5" />
                    Open full live map
                  </button>
                  <button
                    type="button"
                    className="btn-ghost h-8 px-2 text-xs"
                    onClick={() => {
                      onOpenGuard(selected.deviceId);
                      onClose();
                    }}
                  >
                    <Smartphone className="h-3.5 w-3.5" />
                    Open in fleet
                  </button>
                  {selected.incidentId && (
                    <button
                      type="button"
                      className="btn-ghost h-8 px-2 text-xs"
                      onClick={() => {
                        onOpenCaseFile(selected.incidentId as string);
                        onClose();
                      }}
                    >
                      <FileText className="h-3.5 w-3.5" />
                      Case file
                    </button>
                  )}
                </div>
              </section>

              <section className="panel-soft p-4">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <p className="flex items-center gap-2 text-sm font-semibold text-ink">
                      <Activity className="h-4 w-4 text-brand" />
                      Recent device activity
                    </p>
                    <p className="mt-0.5 text-xs leading-5 text-muted">
                      Latest Guard events reported by this device.
                    </p>
                  </div>
                  {eventsBusy && <Spinner className="text-muted" />}
                </div>
                {eventsError && <p className="mt-2 text-xs text-danger-fg">{eventsError}</p>}
                {!eventsBusy && !eventsError && events.length === 0 && (
                  <p className="mt-2 text-xs text-muted">
                    No recent Guard events reported for this device.
                  </p>
                )}
                {events.length > 0 && (
                  <ul className="mt-3 space-y-2">
                    {events.slice(0, 8).map((event) => (
                      <li
                        key={event.id}
                        className="flex items-start gap-2.5 rounded-lg border border-line bg-surface px-3 py-2"
                      >
                        <span
                          className={`mt-1.5 h-2 w-2 shrink-0 rounded-full ${eventTone(event.severity)}`}
                        />
                        <div className="min-w-0 flex-1">
                          <div className="flex flex-wrap items-center gap-x-2 gap-y-0.5">
                            <p className="text-xs font-semibold text-ink">
                              {humanize(event.event_type)}
                            </p>
                            {event.source && (
                              <span className="text-xs text-muted">· {humanize(event.source)}</span>
                            )}
                            <span className="text-xs text-muted">
                              · {relativeTime(event.occurred_at)}
                            </span>
                          </div>
                          <p className="mt-0.5 text-xs leading-5 text-muted">{event.note}</p>
                        </div>
                      </li>
                    ))}
                  </ul>
                )}
              </section>
            </div>
          </div>
        </div>
      )}
    </Modal>
  );
}
