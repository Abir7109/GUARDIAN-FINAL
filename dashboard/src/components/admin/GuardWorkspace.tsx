"use client";

import React, { useMemo, useState } from "react";
import {
  Activity,
  CheckCircle2,
  ChevronRight,
  Lock,
  Map,
  Radio,
  Search,
  Shield,
  ShieldAlert,
  Smartphone,
  Trash2,
  Unlock,
  User,
  Wifi,
  WifiOff,
  XCircle,
} from "lucide-react";
import type { AdminGuardDevice, AdminGuardEvent, GuardCommand } from "@/lib/api";
import {
  classNames,
  commandLabel,
  commandTone,
  deviceName,
  deviceSeenLabel,
  elapsedLabel,
  formatDateTime,
  humanize,
  isStaleArmedDevice,
  locationAgeLabel,
  ownerLabel,
  protectionReadyCount,
  relativeTime,
  severityTone,
  type CommandName,
} from "@/lib/admin-ui";
import { Badge, ConfirmDialog, EmptyState, PageHeader, Progress, StatCard } from "@/components/admin/ui";

type Tab = "devices" | "commands" | "events";

export default function GuardWorkspace({
  devices,
  commands,
  events,
  isAdmin,
  selectedDeviceId,
  onSelectDevice,
  onCommand,
  onCancelCommand,
  onDeleteDevice,
  onOpenMap,
  onToast,
}: {
  devices: AdminGuardDevice[];
  commands: GuardCommand[];
  events: AdminGuardEvent[];
  isAdmin: boolean;
  selectedDeviceId: string | null;
  onSelectDevice: (deviceId: string | null) => void;
  onCommand: (deviceId: string, command: CommandName) => void;
  onCancelCommand: (commandId: string) => Promise<void>;
  onDeleteDevice: (device: AdminGuardDevice) => Promise<void>;
  onOpenMap: () => void;
  onToast: (tone: "success" | "danger" | "warning" | "info", title: string, message?: string) => void;
}) {
  const [tab, setTab] = useState<Tab>("devices");
  const [query, setQuery] = useState("");
  const [view, setView] = useState<"all" | "lockdown" | "online" | "offline">("all");
  const [commandFilter, setCommandFilter] = useState("all");
  const [eventFilter, setEventFilter] = useState("all");
  const [cancelBusy, setCancelBusy] = useState("");
  const [deleteTarget, setDeleteTarget] = useState<AdminGuardDevice | null>(null);
  const [deleteBusy, setDeleteBusy] = useState(false);
  const [deleteError, setDeleteError] = useState("");

  const selected = devices.find((device) => device.id === selectedDeviceId) ?? null;
  const counts = useMemo(
    () => ({
      total: devices.length,
      lockdown: devices.filter((device) => device.lockdown_active).length,
      online: devices.filter((device) => device.online && !device.lockdown_active).length,
      offline: devices.filter((device) => !device.online && !device.lockdown_active).length,
      stale: devices.filter(isStaleArmedDevice).length,
    }),
    [devices]
  );

  const visible = useMemo(() => {
    const needle = query.trim().toLowerCase();
    return [...devices]
      .filter((device) => {
        if (view === "lockdown") return device.lockdown_active;
        if (view === "online") return device.online && !device.lockdown_active;
        if (view === "offline") return !device.online && !device.lockdown_active;
        return true;
      })
      .filter((device) => {
        if (!needle) return true;
        return [deviceName(device), ownerLabel(device), device.user_email, device.device_fingerprint, device.model]
          .filter(Boolean)
          .join(" ")
          .toLowerCase()
          .includes(needle);
      })
      .sort(
        (a, b) =>
          Number(b.lockdown_active) - Number(a.lockdown_active) ||
          Number(b.online) - Number(a.online) ||
          deviceName(a).localeCompare(deviceName(b))
      );
  }, [devices, view, query]);

  const eventDeviceIds = useMemo(() => new Set(devices.map((device) => device.id)), [devices]);
  const visibleEvents = useMemo(
    () =>
      [...events]
        .filter((event) => eventDeviceIds.has(event.device_id))
        .filter((event) => eventFilter === "all" || event.device_id === eventFilter)
        .sort((a, b) => new Date(b.occurred_at).getTime() - new Date(a.occurred_at).getTime())
        .slice(0, 120),
    [events, eventDeviceIds, eventFilter]
  );
  const visibleCommands = useMemo(
    () =>
      [...commands]
        .filter((command) => commandFilter === "all" || command.status === commandFilter)
        .sort((a, b) => new Date(b.requested_at).getTime() - new Date(a.requested_at).getTime()),
    [commands, commandFilter]
  );

  const cancel = async (command: GuardCommand) => {
    if (cancelBusy) return;
    setCancelBusy(command.id);
    try {
      await onCancelCommand(command.id);
      onToast("success", "Command cancelled", `${commandLabel(command.command)} is no longer queued.`);
    } catch (err) {
      onToast("danger", "Cancel failed", err instanceof Error ? err.message : undefined);
    } finally {
      setCancelBusy("");
    }
  };

  const confirmDelete = async () => {
    if (!deleteTarget || deleteBusy) return;
    setDeleteBusy(true);
    setDeleteError("");
    try {
      await onDeleteDevice(deleteTarget);
      onToast("success", "Device removed", `${deviceName(deleteTarget)} and its owner data were deleted.`);
      setDeleteTarget(null);
      onSelectDevice(null);
    } catch (err) {
      setDeleteError(err instanceof Error ? err.message : "Failed to delete the device.");
    } finally {
      setDeleteBusy(false);
    }
  };

  const deviceAction = (device: AdminGuardDevice, command: CommandName) => onCommand(device.id, command);

  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Operate"
        title="Guard fleet"
        description="Devices, protection readiness, audited commands, and the latest telemetry. No simulated device state."
        actions={
          <>
            <button type="button" className="btn-ghost" onClick={onOpenMap}>
              <Map className="h-4 w-4" />
              Live map
            </button>
            <Badge className={severityTone(counts.lockdown > 0 ? "critical" : counts.stale > 0 ? "warning" : "success")}>
              {counts.lockdown > 0 ? `${counts.lockdown} locked` : counts.stale > 0 ? `${counts.stale} quiet armed` : "Fleet nominal"}
            </Badge>
          </>
        }
      />

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard label="Registered" value={counts.total} hint="Guard devices" icon={<Smartphone className="h-4 w-4" />} />
        <StatCard
          label="Online"
          value={counts.online}
          hint={`${counts.offline} offline`}
          icon={<Wifi className="h-4 w-4" />}
          tone={counts.offline > 0 ? "warning" : "success"}
        />
        <StatCard
          label="Lockdown"
          value={counts.lockdown}
          hint={counts.lockdown > 0 ? "Release only after verification" : "No active lockdown"}
          icon={<Lock className="h-4 w-4" />}
          tone={counts.lockdown > 0 ? "danger" : "success"}
        />
        <StatCard
          label="Quiet armed"
          value={counts.stale}
          hint="Offline or no heartbeat 30m+"
          icon={<ShieldAlert className="h-4 w-4" />}
          tone={counts.stale > 0 ? "warning" : "success"}
        />
      </div>

      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="inline-flex rounded-xl border border-line bg-surface p-1">
          {(
            [
              ["devices", "Devices", counts.total],
              ["commands", "Commands", commands.filter((command) => ["pending", "delivered"].includes(command.status)).length],
              ["events", "Events", events.length],
            ] as const
          ).map(([id, label, count]) => (
            <button
              key={id}
              type="button"
              onClick={() => setTab(id)}
              className={classNames(
                "rounded-lg px-3 py-1.5 text-xs font-medium transition",
                tab === id ? "bg-brand-soft text-brand-strong" : "text-muted hover:text-ink"
              )}
            >
              {label} <span className="tabular opacity-70">{count}</span>
            </button>
          ))}
        </div>
        <button type="button" className="btn-soft" onClick={() => onCommand(selected?.id || devices[0]?.id || "", "request_checkin")} disabled={devices.length === 0}>
          <Radio className="h-4 w-4" />
          Send command
        </button>
      </div>

      {tab === "devices" && (
        <div className="grid gap-4 xl:grid-cols-[minmax(0,1.15fr)_minmax(22rem,0.85fr)]">
          <section className="panel overflow-hidden">
            <div className="flex flex-wrap items-center gap-2 border-b border-line p-3">
              <div className="relative min-w-[12rem] flex-1">
                <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted" />
                <input
                  className="field pl-9"
                  placeholder="Search device, owner, fingerprint…"
                  value={query}
                  onChange={(event) => setQuery(event.target.value)}
                />
              </div>
              <div className="flex flex-wrap gap-1">
                {(["all", "lockdown", "online", "offline"] as const).map((item) => (
                  <button
                    key={item}
                    type="button"
                    onClick={() => setView(item)}
                    className={classNames(
                      "rounded-lg px-2.5 py-1.5 text-xs capitalize transition",
                      view === item ? "bg-subtle font-semibold text-ink" : "text-muted hover:text-ink"
                    )}
                  >
                    {item}
                  </button>
                ))}
              </div>
            </div>
            <div className="max-h-[calc(100vh-18rem)] divide-y divide-line overflow-y-auto thin-scrollbar">
              {visible.length === 0 ? (
                <EmptyState icon={<Smartphone className="h-5 w-5" />} title="No devices match" description="Adjust the filters or register a device through the Android app." />
              ) : (
                visible.map((device) => (
                  <button
                    key={device.id}
                    type="button"
                    onClick={() => onSelectDevice(device.id)}
                    className={classNames(
                      "flex w-full items-start gap-3 px-4 py-3 text-left transition",
                      selectedDeviceId === device.id ? "bg-brand-soft/60" : "hover:bg-subtle"
                    )}
                  >
                    <span
                      className={classNames(
                        "mt-0.5 grid h-9 w-9 shrink-0 place-items-center rounded-xl",
                        device.lockdown_active
                          ? "bg-danger-soft text-danger-fg"
                          : device.online
                            ? "bg-success-soft text-success-fg"
                            : "bg-subtle text-muted"
                      )}
                    >
                      {device.lockdown_active ? <Lock className="h-4 w-4" /> : device.online ? <Smartphone className="h-4 w-4" /> : <WifiOff className="h-4 w-4" />}
                    </span>
                    <span className="min-w-0 flex-1">
                      <span className="flex flex-wrap items-center gap-1.5">
                        <span className="truncate text-sm font-medium text-ink">{deviceName(device)}</span>
                        {device.lockdown_active && <Badge className={severityTone("critical")}>Lockdown</Badge>}
                        {device.uninstall_suspected_at && <Badge className={severityTone("warning")}>Possible uninstall</Badge>}
                        {!device.online && <Badge>Offline</Badge>}
                        {device.pending_commands > 0 && <Badge className={severityTone("warning")}>{device.pending_commands} awaiting ack</Badge>}
                      </span>
                      <span className="mt-0.5 block truncate text-xs text-muted">
                        {ownerLabel(device)} · {device.online ? `seen ${deviceSeenLabel(device)}` : `last seen ${deviceSeenLabel(device)}`}
                      </span>
                      <span className="mt-1 flex flex-wrap gap-x-2 gap-y-1 text-xs text-muted">
                        <span>{protectionReadyCount(device)}/4 protection</span>
                        <span>·</span>
                        <span>{device.battery_percent != null ? `${device.battery_percent}%` : "battery unknown"}</span>
                        <span>·</span>
                        <span>{device.armed ? "armed" : "disarmed"}</span>
                      </span>
                    </span>
                    <ChevronRight className="mt-1 h-4 w-4 shrink-0 text-muted" />
                  </button>
                ))
              )}
            </div>
          </section>

          <div className="min-w-0">
            {!selected ? (
              <section className="panel">
                <EmptyState
                  icon={<Shield className="h-5 w-5" />}
                  title="Select a device"
                  description="Review protection controls, location freshness, commands, and audit actions."
                />
              </section>
            ) : (
              <section className="panel overflow-hidden">
                <div className="flex flex-wrap items-start justify-between gap-3 border-b border-line p-4">
                  <div className="min-w-0">
                    <div className="flex flex-wrap items-center gap-2">
                      <h2 className="truncate text-base font-semibold text-ink">{deviceName(selected)}</h2>
                      {selected.lockdown_active ? (
                        <Badge className={severityTone("critical")}>Lockdown active</Badge>
                      ) : selected.online ? (
                        <Badge className={severityTone("success")}>Online</Badge>
                      ) : (
                        <Badge>Offline</Badge>
                      )}
                      {selected.uninstall_suspected_at && (
                        <Badge className={severityTone("warning")}>Possible uninstall</Badge>
                      )}
                    </div>
                    <p className="mt-1 flex flex-wrap items-center gap-1.5 text-xs text-muted">
                      <User className="h-3.5 w-3.5" />
                      {ownerLabel(selected)} · {selected.user_email || "email unavailable"}
                    </p>
                  </div>
                  {isAdmin && (
                    <button
                      type="button"
                      className="btn-ghost h-8 px-2 text-danger-fg hover:bg-danger-soft"
                      onClick={() => {
                        setDeleteError("");
                        setDeleteTarget(selected);
                      }}
                      title="Delete device and owner account"
                    >
                      <Trash2 className="h-4 w-4" />
                      Remove
                    </button>
                  )}
                </div>

                <div className="grid gap-px bg-line sm:grid-cols-2">
                  {[
                    ["Device", `${selected.brand || selected.manufacturer || "Unknown"} ${selected.model || ""}`.trim()],
                    ["Android", selected.android_version || "Unknown"],
                    ["App", selected.app_version || "Unknown"],
                    ["SIM", selected.sim_state || "Unknown"],
                    ["Battery", selected.battery_percent != null ? `${selected.battery_percent}%` : "Unknown"],
                    ["Network", selected.network_type || "Unknown"],
                    ["Last seen", `${deviceSeenLabel(selected)} · ${formatDateTime(selected.last_seen_at)}`],
                    ["Location", `${locationAgeLabel(selected.location_age_seconds)} · ${selected.last_location_source || "source unknown"}`],
                  ].map(([label, value]) => (
                    <div key={label} className="bg-surface px-4 py-2.5">
                      <p className="g-label">{label}</p>
                      <p className="mt-0.5 truncate text-xs text-ink">{value}</p>
                    </div>
                  ))}
                </div>

                <div className="space-y-4 border-t border-line p-4">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <p className="text-sm font-semibold text-ink">Protection readiness</p>
                      <p className="mt-0.5 text-xs text-muted">{protectionReadyCount(selected)} of 4 controls reported active.</p>
                    </div>
                    <Badge className={severityTone(protectionReadyCount(selected) === 4 ? "success" : "warning")}>
                      {protectionReadyCount(selected) === 4 ? "Protected" : "Needs attention"}
                    </Badge>
                  </div>
                  <Progress value={(protectionReadyCount(selected) / 4) * 100} tone={protectionReadyCount(selected) === 4 ? "brand" : "warning"} />
                  <div className="grid grid-cols-2 gap-2 text-xs">
                    {[
                      ["Secure lock", selected.secure_lock],
                      ["Device admin", selected.device_admin],
                      ["Accessibility", selected.accessibility_enabled],
                      ["Overlay", selected.overlay_enabled],
                      ["Notification listener", selected.notification_listener],
                      ["Protection service", selected.protection_service_running],
                    ].map(([label, ready]) => (
                      <span key={String(label)} className={ready ? "flex items-center gap-1.5 text-success-fg" : "flex items-center gap-1.5 text-muted"}>
                        {ready ? <CheckCircle2 className="h-3.5 w-3.5" /> : <XCircle className="h-3.5 w-3.5" />}
                        {label}
                      </span>
                    ))}
                  </div>

                  {selected.lockdown_active ? (
                    <div className="rounded-xl border border-danger/30 bg-danger-soft p-3">
                      <p className="flex items-center gap-2 text-sm font-semibold text-danger-fg">
                        <Lock className="h-4 w-4" />
                        Lockdown is active
                      </p>
                      <p className="mt-1 text-xs leading-5 text-danger-fg">
                        The device remains locked until release is queued and acknowledged, or the on-device PIN is used.
                      </p>
                      <div className="mt-2 flex flex-wrap gap-2">
                        {isAdmin ? (
                          <>
                            <button type="button" className="btn-danger-soft bg-surface/70" onClick={() => deviceAction(selected, "end_lockdown")}>
                              <Unlock className="h-4 w-4" />
                              Release lockdown
                            </button>
                            <button type="button" className="btn-danger-soft bg-surface/70" onClick={() => deviceAction(selected, "stop_siren")}>
                              Stop siren
                            </button>
                          </>
                        ) : (
                          <button type="button" className="btn-soft" onClick={() => deviceAction(selected, "request_checkin")}>
                            Request check-in
                          </button>
                        )}
                      </div>
                    </div>
                  ) : (
                    <div className="flex flex-wrap gap-2">
                      <button type="button" className="btn-primary" onClick={() => deviceAction(selected, "request_checkin")}>
                        Request check-in
                      </button>
                      {isAdmin && (
                        <>
                          <button type="button" className="btn-ghost" onClick={() => deviceAction(selected, "sync_now")}>
                            <Radio className="h-4 w-4" />
                            Immediate sync
                          </button>
                          <button type="button" className="btn-ghost" onClick={() => deviceAction(selected, "request_location_ping")}>
                            Location ping
                          </button>
                          <button type="button" className="btn-danger-soft ml-auto" onClick={() => deviceAction(selected, "engage_lockdown")}>
                            <Lock className="h-4 w-4" />
                            Lockdown
                          </button>
                        </>
                      )}
                    </div>
                  )}

                  <div className="rounded-lg border border-line bg-subtle px-3 py-2 text-xs text-muted">
                    {selected.online ? (
                      <>
                        <Wifi className="mr-1 inline h-3.5 w-3.5" />
                        Online {deviceSeenLabel(selected)}. Location {locationAgeLabel(selected.location_age_seconds)}.
                      </>
                    ) : (
                      <>
                        <WifiOff className="mr-1 inline h-3.5 w-3.5" />
                        Offline. Last heartbeat {deviceSeenLabel(selected)}. Commands queue until the device syncs.
                      </>
                    )}
                  </div>

                  {selected.uninstall_suspected_at && (
                    <div className="rounded-xl border border-warning/30 bg-warning-soft p-3">
                      <p className="flex items-center gap-2 text-sm font-semibold text-warning-fg">
                        <ShieldAlert className="h-4 w-4" />
                        Possible app uninstall / stopped reporting
                      </p>
                      <p className="mt-1 text-xs leading-5 text-warning-fg">
                        Detected {formatDateTime(selected.uninstall_suspected_at)} (
                        {selected.uninstall_suspected_reason === "fcm_token_invalid"
                          ? "push token invalid"
                          : "telemetry silence"}
                        ). Android has no uninstall callback; contact{" "}
                        {selected.user_email || "the user"} to confirm why the app was removed.
                      </p>
                    </div>
                  )}

                  <div>
                    <p className="g-label mb-1.5">Recent device events</p>
                    <div className="space-y-1.5">
                      {events
                        .filter((event) => event.device_id === selected.id)
                        .slice(0, 5)
                        .map((event) => (
                          <div key={event.id} className="flex items-start gap-2 rounded-lg border border-line bg-surface px-2.5 py-2">
                            <Activity className="mt-0.5 h-3.5 w-3.5 shrink-0 text-muted" />
                            <div className="min-w-0 flex-1">
                              <p className="truncate text-xs font-medium text-ink">{humanize(event.event_type)}</p>
                              <p className="truncate text-xs text-muted">{event.note}</p>
                            </div>
                            <span className="shrink-0 text-xs text-muted">{relativeTime(event.occurred_at)}</span>
                          </div>
                        ))}
                      {events.filter((event) => event.device_id === selected.id).length === 0 && (
                        <p className="text-xs text-muted">No Guard events recorded.</p>
                      )}
                    </div>
                  </div>
                </div>
              </section>
            )}
          </div>
        </div>
      )}

      {tab === "commands" && (
        <section className="panel overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-line p-3">
            <div className="flex flex-wrap gap-1">
              {["all", "pending", "delivered", "acknowledged", "failed", "rejected", "expired", "cancelled"].map((status) => (
                <button
                  key={status}
                  type="button"
                  onClick={() => setCommandFilter(status)}
                  className={classNames(
                    "rounded-lg px-2.5 py-1.5 text-xs capitalize transition",
                    commandFilter === status ? "bg-subtle font-semibold text-ink" : "text-muted hover:text-ink"
                  )}
                >
                  {status}
                </button>
              ))}
            </div>
            <p className="text-xs text-muted">{visibleCommands.length} commands</p>
          </div>
          {visibleCommands.length === 0 ? (
            <EmptyState icon={<Radio className="h-5 w-5" />} title="No commands" description="Commands queued from the fleet or emergency response appear here." />
          ) : (
            <div className="divide-y divide-line">
              {visibleCommands.map((command) => {
                const device = devices.find((item) => item.id === command.device_id);
                const canCancel = ["pending", "delivered"].includes(command.status) && isAdmin;
                return (
                  <div key={command.id} className="flex flex-wrap items-start gap-3 px-4 py-3">
                    <span className="mt-0.5 grid h-8 w-8 shrink-0 place-items-center rounded-lg bg-subtle text-muted">
                      {command.command === "engage_lockdown" || command.command === "end_lockdown" ? <Lock className="h-4 w-4" /> : <Radio className="h-4 w-4" />}
                    </span>
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <p className="text-sm font-medium text-ink">{commandLabel(command.command)}</p>
                        <Badge className={commandTone(command.status)}>{humanize(command.status)}</Badge>
                      </div>
                      <p className="mt-0.5 text-xs text-muted">
                        {device ? deviceName(device) : command.device_id.slice(0, 10)} · requested {elapsedLabel(command.requested_at)} ago · expires{" "}
                        {command.expires_at ? formatDateTime(command.expires_at) : "not set"}
                      </p>
                      <p className="mt-1 text-xs leading-5 text-ink">{command.reason || "No reason recorded."}</p>
                      {command.last_error && <p className="mt-1 text-xs text-danger-fg">{command.last_error}</p>}
                    </div>
                    {canCancel && (
                      <button type="button" className="btn-ghost h-8 px-2 text-xs" onClick={() => cancel(command)} disabled={cancelBusy === command.id}>
                        {cancelBusy === command.id ? "Cancelling…" : "Cancel"}
                      </button>
                    )}
                  </div>
                );
              })}
            </div>
          )}
        </section>
      )}

      {tab === "events" && (
        <section className="panel overflow-hidden">
          <div className="flex flex-wrap items-center justify-between gap-2 border-b border-line p-3">
            <select className="field h-9 w-auto min-w-[13rem]" value={eventFilter} onChange={(event) => setEventFilter(event.target.value)}>
              <option value="all">All devices</option>
              {devices.map((device) => (
                <option key={device.id} value={device.id}>
                  {deviceName(device)}
                </option>
              ))}
            </select>
            <p className="text-xs text-muted">{visibleEvents.length} recent events</p>
          </div>
          {visibleEvents.length === 0 ? (
            <EmptyState icon={<Activity className="h-5 w-5" />} title="No Guard events" description="Live Guard telemetry appears here after the next sync." />
          ) : (
            <div className="divide-y divide-line">
              {visibleEvents.map((event) => {
                const device = devices.find((item) => item.id === event.device_id);
                return (
                  <div key={event.id} className="flex items-start gap-3 px-4 py-3">
                    <span
                      className={classNames(
                        "mt-0.5 h-2 w-2 shrink-0 rounded-full",
                        event.severity === "critical" ? "bg-danger" : event.severity === "warning" ? "bg-warning" : "bg-info"
                      )}
                    />
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center gap-1.5">
                        <p className="text-sm font-medium text-ink">{humanize(event.event_type)}</p>
                        <Badge className={severityTone(event.severity)}>{humanize(event.severity)}</Badge>
                      </div>
                      <p className="mt-0.5 text-xs text-muted">
                        {device ? deviceName(device) : event.device_id.slice(0, 10)} · {event.source || "device"} · {formatDateTime(event.occurred_at)}
                      </p>
                      <p className="mt-1 text-xs leading-5 text-ink">{event.note}</p>
                    </div>
                    <span className="shrink-0 text-xs text-muted">{relativeTime(event.occurred_at)}</span>
                  </div>
                );
              })}
            </div>
          )}
        </section>
      )}

      <ConfirmDialog
        open={Boolean(deleteTarget)}
        onClose={() => {
          if (!deleteBusy) {
            setDeleteTarget(null);
            setDeleteError("");
          }
        }}
        title={deleteTarget ? `Delete ${deviceName(deleteTarget)}?` : "Delete device"}
        description={
          deleteTarget
            ? `This removes the Guard device and permanently deletes its owner account (${ownerLabel(deleteTarget)}), including incidents, contacts, captured photos, alerts, commands, and notifications. This cannot be undone.`
            : ""
        }
        confirmLabel="Delete device and owner"
        requireText={deleteTarget ? `DELETE ${deviceName(deleteTarget)}` : undefined}
        requireHint={deleteTarget ? `Type DELETE ${deviceName(deleteTarget)} to confirm` : undefined}
        busy={deleteBusy}
        error={deleteError}
        onConfirm={confirmDelete}
      />
    </div>
  );
}
