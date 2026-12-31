"use client";

import React, { useMemo } from "react";
import {
  Activity,
  ArrowRight,
  CheckCircle2,
  ChevronRight,
  Clock3,
  FileWarning,
  Lock,
  MapPin,
  PowerOff,
  Radio,
  ShieldAlert,
  Smartphone,
} from "lucide-react";
import type {
  AdminGuardDevice,
  AdminGuardEvent,
  AdminIncident,
  AuditLogEntry,
  CaseFileListItem,
  DashboardResponse,
  GuardCommand,
  LiveMapResponse,
} from "@/lib/api";
import type { TabId } from "@/lib/navigation";
import {
  buildAttentionItems,
  classNames,
  deviceName,
  deviceSeenLabel,
  elapsedLabel,
  formatDateTime,
  humanize,
  relativeTime,
  severityTone,
  type CriticalItem,
} from "@/lib/admin-ui";
import { Badge, EmptyState, PageHeader, SectionHeading, StatCard } from "@/components/admin/ui";

export default function OperationsHome({
  dashboard,
  incidents,
  guardDevices,
  guardEvents,
  commands,
  criticalItems,
  caseFiles,
  liveMap,
  auditLogs,
  loading,
  onNavigate,
  onOpenEmergency,
  onOpenIncident,
  onOpenGuard,
  onOpenCaseFile,
}: {
  dashboard: DashboardResponse | null;
  incidents: AdminIncident[];
  guardDevices: AdminGuardDevice[];
  guardEvents: AdminGuardEvent[];
  commands: GuardCommand[];
  criticalItems: CriticalItem[];
  caseFiles: CaseFileListItem[];
  liveMap: LiveMapResponse | null;
  auditLogs: AuditLogEntry[];
  loading: boolean;
  onNavigate: (tab: TabId) => void;
  onOpenEmergency: () => void;
  onOpenIncident: (incident: AdminIncident) => void;
  onOpenGuard: (deviceId: string) => void;
  onOpenCaseFile: (incidentId: string) => void;
}) {
  const lockdowns = guardDevices.filter((device) => device.lockdown_active).length;
  const online = guardDevices.filter((device) => device.online).length;
  const reviewQueue = incidents.filter((incident) =>
    ["submitted_for_review", "under_review", "additional_info_requested"].includes(incident.status)
  );
  const attention = useMemo(
    () =>
      buildAttentionItems({
        criticalItems,
        incidents,
        devices: guardDevices,
        commands,
        onOpenEmergency,
        onOpenIncident,
        onOpenGuard,
      }),
    [criticalItems, incidents, guardDevices, commands, onOpenEmergency, onOpenIncident, onOpenGuard]
  );

  const recentIncidents = useMemo(
    () =>
      [...incidents]
        .sort((a, b) => new Date(b.occurred_at).getTime() - new Date(a.occurred_at).getTime())
        .slice(0, 5),
    [incidents]
  );
  const recentEvents = useMemo(
    () =>
      [...guardEvents]
        .sort((a, b) => new Date(b.occurred_at).getTime() - new Date(a.occurred_at).getTime())
        .slice(0, 6),
    [guardEvents]
  );
  const recentActivity = dashboard?.recent_activity?.slice(0, 6) ?? [];
  const staleArmed = guardDevices.filter(
    (device) => device.armed && (!device.online || (device.seconds_since_seen ?? 0) > 1800)
  ).length;
  const primaryCritical = criticalItems[0];
  const oldestCritical =
    criticalItems.length > 0
      ? criticalItems.reduce((oldest, item) =>
          new Date(item.occurredAt).getTime() < new Date(oldest.occurredAt).getTime() ? item : oldest
        )
      : null;

  return (
    <div className="space-y-5 animate-fade-in">
      <PageHeader
        eyebrow="Operations"
        title="What needs attention now"
        description="Live emergencies, lockdowns, and review work are surfaced first. Nothing on this page is simulated."
        actions={
          criticalItems.length > 0 ? (
            <button type="button" className="btn-danger" onClick={onOpenEmergency}>
              <ShieldAlert className="h-4 w-4" />
              Open emergency response
            </button>
          ) : (
            <span className="inline-flex items-center gap-2 rounded-lg border border-success/25 bg-success-soft px-3 py-2 text-xs font-semibold text-success-fg">
              <CheckCircle2 className="h-4 w-4" />
              No active critical items
            </span>
          )
        }
      />

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard
          label="Critical now"
          value={criticalItems.length}
          hint={
            criticalItems.length > 0
              ? oldestCritical
                ? `Oldest active ${elapsedLabel(oldestCritical.occurredAt)}`
                : "Needs operator review"
              : "Emergency and lockdown clear"
          }
          icon={<ShieldAlert className="h-4 w-4" />}
          tone={criticalItems.length > 0 ? "danger" : "success"}
          onClick={criticalItems.length > 0 ? onOpenEmergency : undefined}
        />
        <StatCard
          label="Lockdowns"
          value={lockdowns}
          hint={lockdowns > 0 ? "Persisted device state" : "No device locked"}
          icon={<Lock className="h-4 w-4" />}
          tone={lockdowns > 0 ? "danger" : "default"}
          onClick={() => onNavigate("guard")}
        />
        <StatCard
          label="Review queue"
          value={reviewQueue.length}
          hint={`${incidents.filter((incident) => incident.status === "active").length} active incidents`}
          icon={<FileWarning className="h-4 w-4" />}
          tone={reviewQueue.length > 0 ? "warning" : "success"}
          onClick={() => onNavigate("incidents")}
        />
        <StatCard
          label="Guard online"
          value={`${online}/${guardDevices.length}`}
          hint={`${staleArmed} armed ${staleArmed === 1 ? "device" : "devices"} quiet or offline`}
          icon={<Smartphone className="h-4 w-4" />}
          tone={staleArmed > 0 ? "warning" : "success"}
          onClick={() => onNavigate("guard")}
        />
      </div>

      {primaryCritical && (
        <section className="panel-danger overflow-hidden">
          <div className="flex flex-wrap items-start justify-between gap-4 p-5">
            <div className="flex min-w-0 items-start gap-4">
              <span className="grid h-12 w-12 shrink-0 place-items-center rounded-xl bg-danger/12 text-danger-fg">
                {primaryCritical.kind === "lockdown" ? (
                  <Lock className="h-6 w-6" />
                ) : primaryCritical.kind === "shutdown" ? (
                  <PowerOff className="h-6 w-6" />
                ) : (
                  <ShieldAlert className="h-6 w-6" />
                )}
              </span>
              <div className="min-w-0">
                <div className="flex flex-wrap items-center gap-2">
                  <p className="g-label text-danger-fg">
                    {primaryCritical.kind === "lockdown"
                      ? "Persisted lockdown"
                      : primaryCritical.kind === "shutdown"
                        ? "Forced power-off"
                        : "Live emergency"}
                  </p>
                  <Badge className="border-danger/30 bg-surface/70 text-danger-fg">
                    Active {elapsedLabel(primaryCritical.occurredAt)}
                  </Badge>
                  {criticalItems.length > 1 && <Badge>+{criticalItems.length - 1} more</Badge>}
                </div>
                <h2 className="mt-1 text-xl font-semibold tracking-tight text-ink">{primaryCritical.title}</h2>
                <p className="mt-1 text-sm text-ink">
                  {primaryCritical.deviceLabel} — {primaryCritical.ownerLabel}
                </p>
                <p className="mt-2 max-w-3xl text-sm leading-6 text-muted">{primaryCritical.note}</p>
                <div className="mt-3 flex flex-wrap items-center gap-3 text-xs text-muted">
                  <span className="capitalize">{humanize(primaryCritical.category)}</span>
                  <span className="inline-flex items-center gap-1">
                    <MapPin className="h-3.5 w-3.5" />
                    {primaryCritical.device?.last_location_at
                      ? `Location ${relativeTime(primaryCritical.device.last_location_at)}`
                      : "No fresh location"}
                  </span>
                  {primaryCritical.emergencyContact && (
                    <span className="inline-flex items-center gap-1">
                      <Radio className="h-3.5 w-3.5" />
                      Contact {primaryCritical.emergencyContact.name}
                    </span>
                  )}
                </div>
              </div>
            </div>
            <div className="flex flex-wrap gap-2">
              <button type="button" className="btn-danger" onClick={onOpenEmergency}>
                Open response
                <ArrowRight className="h-4 w-4" />
              </button>
              {primaryCritical.incidentId && (
                <button
                  type="button"
                  className="btn-secondary"
                  onClick={() => onOpenCaseFile(primaryCritical.incidentId as string)}
                >
                  Case file
                </button>
              )}
            </div>
          </div>
          {criticalItems.length > 1 && (
            <div className="grid gap-px border-t border-danger/20 bg-danger/10 sm:grid-cols-2">
              {criticalItems.slice(1, 4).map((item) => (
                <button
                  key={item.key}
                  type="button"
                  onClick={onOpenEmergency}
                  className="flex items-center gap-3 bg-surface px-4 py-3 text-left transition hover:bg-subtle"
                >
                  {item.kind === "lockdown" ? (
                    <Lock className="h-4 w-4 shrink-0 text-danger" />
                  ) : item.kind === "shutdown" ? (
                    <PowerOff className="h-4 w-4 shrink-0 text-danger" />
                  ) : (
                    <ShieldAlert className="h-4 w-4 shrink-0 text-danger" />
                  )}
                  <span className="min-w-0 flex-1">
                    <span className="block truncate text-sm font-medium text-ink">{item.title}</span>
                    <span className="block truncate text-xs text-muted">{item.deviceLabel} • {elapsedLabel(item.occurredAt)}</span>
                  </span>
                  <ChevronRight className="h-4 w-4 shrink-0 text-muted" />
                </button>
              ))}
            </div>
          )}
        </section>
      )}

      <div className="grid gap-5 xl:grid-cols-[minmax(0,1.45fr)_minmax(0,1fr)]">
        <section className="panel">
          <div className="border-b border-line p-4">
            <SectionHeading
              title="Attention queue"
              description="Critical incidents, quiet armed devices, and failed commands, ranked by urgency."
              actions={
                <button type="button" className="btn-ghost" onClick={() => onNavigate("incidents")}>
                  All incidents
                  <ChevronRight className="h-4 w-4" />
                </button>
              }
            />
          </div>
          {attention.length === 0 ? (
            <EmptyState
              icon={<CheckCircle2 className="h-5 w-5" />}
              title="Queue clear"
              description="No active emergencies, stale armed devices, or failed commands need attention."
            />
          ) : (
            <div className="divide-y divide-line">
              {attention.map((item) => (
                <div key={item.id} className="flex flex-wrap items-center gap-3 px-4 py-3">
                  <span
                    className={classNames(
                      "h-2 w-2 shrink-0 rounded-full",
                      item.severity === "critical"
                        ? "bg-danger"
                        : item.severity === "high"
                          ? "bg-warning"
                          : "bg-info"
                    )}
                  />
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-medium text-ink">{item.title}</p>
                    <p className="truncate text-xs text-muted">{item.detail}</p>
                  </div>
                  <span className="text-xs text-muted">{item.age}</span>
                  <button type="button" className="btn-ghost h-8 px-2 text-xs" onClick={item.action}>
                    {item.actionLabel}
                    <ChevronRight className="h-3.5 w-3.5" />
                  </button>
                </div>
              ))}
            </div>
          )}
        </section>

        <section className="panel">
          <div className="border-b border-line p-4">
            <SectionHeading
              title="Fleet readiness"
              description={`${online} online • ${lockdowns} locked • ${guardDevices.length - online} offline`}
              actions={
                <button type="button" className="btn-ghost" onClick={() => onNavigate("guard")}>
                  Manage
                  <ChevronRight className="h-4 w-4" />
                </button>
              }
            />
          </div>
          <div className="space-y-2 p-4">
            {guardDevices.length === 0 ? (
              <p className="py-6 text-center text-sm text-muted">No Guard devices registered.</p>
            ) : (
              [...guardDevices]
                .sort(
                  (a, b) =>
                    Number(b.lockdown_active) - Number(a.lockdown_active) ||
                    Number(b.online) - Number(a.online)
                )
                .slice(0, 6)
                .map((device) => (
                  <button
                    key={device.id}
                    type="button"
                    onClick={() => onOpenGuard(device.id)}
                    className="flex w-full items-center gap-3 rounded-xl border border-line bg-surface px-3 py-2.5 text-left transition hover:border-brand/30 hover:bg-subtle"
                  >
                    <span
                      className={classNames(
                        "grid h-8 w-8 shrink-0 place-items-center rounded-lg",
                        device.lockdown_active
                          ? "bg-danger-soft text-danger-fg"
                          : device.online
                            ? "bg-success-soft text-success-fg"
                            : "bg-subtle text-muted"
                      )}
                    >
                      {device.lockdown_active ? <Lock className="h-4 w-4" /> : <Smartphone className="h-4 w-4" />}
                    </span>
                    <span className="min-w-0 flex-1">
                      <span className="block truncate text-sm font-medium text-ink">{deviceName(device)}</span>
                      <span className="block truncate text-xs text-muted">
                        {device.lockdown_active ? "Lockdown active" : device.online ? `Online • ${deviceSeenLabel(device)}` : `Offline • ${deviceSeenLabel(device)}`}
                      </span>
                    </span>
                    <span className="text-xs text-muted">{device.battery_percent != null ? `${device.battery_percent}%` : ""}</span>
                  </button>
                ))
            )}
          </div>
          <div className="border-t border-line px-4 py-3">
            <button
              type="button"
              onClick={() => onNavigate("map")}
              className="flex w-full items-center justify-between rounded-lg text-sm font-medium text-brand-strong"
            >
              Open live map
              <ArrowRight className="h-4 w-4" />
            </button>
          </div>
        </section>
      </div>

      <div className="grid gap-5 xl:grid-cols-2">
        <section className="panel">
          <div className="flex items-center justify-between border-b border-line p-4">
            <SectionHeading title="Recent incidents" description="Newest reports across the case queue." />
            <button type="button" className="btn-ghost" onClick={() => onNavigate("incidents")}>
              View all
            </button>
          </div>
          {recentIncidents.length === 0 ? (
            <EmptyState title="No incidents" description="New incident reports will appear here." />
          ) : (
            <div className="divide-y divide-line">
              {recentIncidents.map((incident) => (
                <button
                  key={incident.id}
                  type="button"
                  onClick={() => onOpenIncident(incident)}
                  className="flex w-full items-center gap-3 px-4 py-3 text-left transition hover:bg-subtle"
                >
                  <span className="grid h-8 w-8 shrink-0 place-items-center rounded-lg bg-subtle text-muted">
                    <FileWarning className="h-4 w-4" />
                  </span>
                  <span className="min-w-0 flex-1">
                    <span className="block truncate text-sm font-medium text-ink">{incident.title}</span>
                    <span className="block truncate text-xs text-muted">
                      {incident.device_name || "Unknown device"} • {relativeTime(incident.occurred_at)}
                    </span>
                  </span>
                  <Badge className={severityTone(incident.status === "active" ? "critical" : "medium")}>
                    {humanize(incident.status)}
                  </Badge>
                </button>
              ))}
            </div>
          )}
        </section>

        <section className="panel">
          <div className="flex items-center justify-between border-b border-line p-4">
            <SectionHeading title="Guard and system activity" description="Latest Guard telemetry and administrator actions." />
            <button type="button" className="btn-ghost" onClick={() => onNavigate("audit")}>
              Audit
            </button>
          </div>
          <div className="divide-y divide-line">
            {recentEvents.slice(0, 4).map((event) => (
              <div key={event.id} className="flex items-start gap-3 px-4 py-3">
                <Activity className="mt-0.5 h-4 w-4 shrink-0 text-muted" />
                <div className="min-w-0 flex-1">
                  <p className="text-sm text-ink">
                    <span className="font-medium">{humanize(event.event_type)}</span>{" "}
                    <span className="text-muted">on {guardDevices.find((device) => device.id === event.device_id)?.label || event.device_id.slice(0, 8)}</span>
                  </p>
                  <p className="truncate text-xs text-muted">{event.note}</p>
                </div>
                <span className="text-xs text-muted">{relativeTime(event.occurred_at)}</span>
              </div>
            ))}
            {recentActivity.slice(0, 2).map((activity) => (
              <div key={activity.id} className="flex items-start gap-3 px-4 py-3">
                <Clock3 className="mt-0.5 h-4 w-4 shrink-0 text-muted" />
                <div className="min-w-0 flex-1">
                  <p className="text-sm text-ink">
                    <span className="font-medium">{humanize(activity.event_type)}</span>{" "}
                    <span className="text-muted">by {activity.actor_role}</span>
                  </p>
                  <p className="truncate text-xs text-muted">{activity.note}</p>
                </div>
                <span className="text-xs text-muted">{relativeTime(activity.timestamp)}</span>
              </div>
            ))}
            {recentEvents.length === 0 && recentActivity.length === 0 && (
              <EmptyState title="No activity yet" description="Guard events and admin actions will appear here." />
            )}
          </div>
          <div className="border-t border-line px-4 py-2.5 text-xs text-muted">
            {caseFiles.length} case files • {commands.length} recent commands •{" "}
            {auditLogs.length > 0 ? `Audit updated ${relativeTime(auditLogs[0]?.created_at)}` : "Audit log available"}
          </div>
        </section>
      </div>

      <div className="panel flex flex-wrap items-center justify-between gap-3 p-4">
        <div>
          <p className="text-sm font-semibold text-ink">Coverage snapshot</p>
          <p className="mt-0.5 text-xs text-muted">
            {liveMap
              ? `${liveMap.devices.length} devices reporting to the live map • generated ${formatDateTime(liveMap.generated_at)}`
              : "Live map is loading. Emergency data still appears in the ribbon and response drawer."}
          </p>
        </div>
        <div className="flex flex-wrap gap-2">
          <Badge className={severityTone(loading ? "medium" : "success")}>{loading ? "Refreshing" : "Polling every 12s"}</Badge>
          <button type="button" className="btn-ghost" onClick={() => onNavigate("casefiles")}>
            Case files
            <ChevronRight className="h-4 w-4" />
          </button>
          <button type="button" className="btn-ghost" onClick={() => onNavigate("map")}>
            Live map
            <ChevronRight className="h-4 w-4" />
          </button>
        </div>
      </div>
    </div>
  );
}
