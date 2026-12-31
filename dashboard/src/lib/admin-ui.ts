import { mediaUrl } from "@/lib/api";
import type {
  AdminGuardDevice,
  AdminIncident,
  EmergencyContactSummary,
  GuardCommand,
  LiveMapEmergency,
  LiveMapShutdownAlert,
} from "@/lib/api";

export function classNames(...values: Array<string | false | null | undefined>): string {
  return values.filter(Boolean).join(" ");
}

export function humanize(value?: string | null): string {
  if (!value) return "Unknown";
  return value
    .replace(/_/g, " ")
    .replace(/\b\w/g, (letter) => letter.toUpperCase());
}

export function normalizeDate(value?: string | null): Date | null {
  if (!value) return null;
  const normalized = /(?:Z|[+-]\d{2}:\d{2})$/i.test(value) ? value : `${value}Z`;
  const date = new Date(normalized);
  return Number.isNaN(date.getTime()) ? null : date;
}

export function formatDateTime(value?: string | null): string {
  const date = normalizeDate(value);
  return date ? date.toLocaleString() : "Not provided";
}

export function formatTime(value?: string | null): string {
  const date = normalizeDate(value);
  return date ? date.toLocaleTimeString([], { hour: "2-digit", minute: "2-digit" }) : "—";
}

export function formatDay(value?: string | null): string {
  const date = normalizeDate(value);
  return date
    ? date.toLocaleDateString([], { month: "short", day: "numeric" })
    : "Not provided";
}

export function relativeTime(value?: string | null): string {
  const date = normalizeDate(value);
  if (!date) return "time unknown";
  const diff = Date.now() - date.getTime();
  if (Number.isNaN(diff)) return "time unknown";
  if (diff < 0) return "just now";
  const seconds = Math.floor(diff / 1000);
  if (seconds < 45) return "just now";
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) return `${Math.max(1, minutes)}m ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  const days = Math.floor(hours / 24);
  return `${days}d ago`;
}

export function elapsedLabel(value?: string | null): string {
  const date = normalizeDate(value);
  if (!date) return "elapsed time unknown";
  const diff = Math.max(0, Date.now() - date.getTime());
  const minutes = Math.floor(diff / 60000);
  if (minutes < 1) return "under a minute";
  if (minutes < 60) return `${minutes} min`;
  const hours = Math.floor(minutes / 60);
  const remainingMinutes = minutes % 60;
  if (hours < 24) return `${hours}h ${remainingMinutes}m`;
  const days = Math.floor(hours / 24);
  return `${days}d ${hours % 24}h`;
}

export function compactNumber(value?: number | null): string {
  if (value == null) return "—";
  if (value >= 1_000_000) return `${(value / 1_000_000).toFixed(1)}M`;
  if (value >= 1_000) return `${(value / 1_000).toFixed(1)}k`;
  return String(value);
}

export function formatDuration(seconds?: number | null): string {
  const total = Math.max(0, Math.round(seconds ?? 0));
  const hours = Math.floor(total / 3600);
  const minutes = Math.floor((total % 3600) / 60);
  if (hours > 0) return `${hours}h ${String(minutes).padStart(2, "0")}m`;
  return `${minutes}m`;
}

export function deviceName(device?: AdminGuardDevice | null): string {
  if (!device) return "Unknown device";
  return (
    device.label ||
    `${device.brand || device.manufacturer || ""} ${device.model || ""}`.trim() ||
    device.device_fingerprint.slice(0, 12)
  );
}

export function ownerLabel(device?: AdminGuardDevice | null): string {
  if (!device) return "Owner unknown";
  return device.user_name || device.user_email || device.user_id;
}

export function deviceSeenLabel(device?: AdminGuardDevice | null): string {
  if (!device) return "never seen";
  if (device.seconds_since_seen == null) return "never seen";
  const seconds = Math.max(0, Math.floor(device.seconds_since_seen));
  if (seconds < 60) return `${seconds}s ago`;
  if (seconds < 3600) return `${Math.floor(seconds / 60)}m ago`;
  if (seconds < 86400) return `${Math.floor(seconds / 3600)}h ago`;
  return `${Math.floor(seconds / 86400)}d ago`;
}

export function locationAgeLabel(seconds?: number | null): string {
  if (seconds == null) return "no location";
  if (seconds < 60) return `${Math.max(0, Math.floor(seconds))}s ago`;
  if (seconds < 3600) return `${Math.floor(seconds / 60)}m ago`;
  if (seconds < 86400) return `${Math.floor(seconds / 3600)}h ago`;
  return `${Math.floor(seconds / 86400)}d ago`;
}

export function protectionReadyCount(device: AdminGuardDevice): number {
  return [
    device.secure_lock,
    device.device_admin,
    device.accessibility_enabled,
    device.overlay_enabled,
  ].filter(Boolean).length;
}

export function isStaleArmedDevice(device: AdminGuardDevice): boolean {
  if (!device.armed) return false;
  if (!device.online) return true;
  return (device.seconds_since_seen ?? 0) > 30 * 60;
}

export type CriticalItem = {
  key: string;
  kind: "emergency" | "lockdown" | "shutdown";
  incidentId?: string;
  deviceId: string;
  title: string;
  deviceLabel: string;
  ownerLabel: string;
  category: string;
  severity: "critical" | "high" | "medium" | "low";
  status: string;
  note: string;
  occurredAt: string;
  caseFileStatus?: string;
  emergencyContact?: EmergencyContactSummary | null;
  device?: AdminGuardDevice;
  photoUrl?: string | null;
  photoCapturedAt?: string | null;
  eventType?: string | null;
};

const CRITICAL_KIND_ORDER: Record<CriticalItem["kind"], number> = {
  emergency: 0,
  shutdown: 1,
  lockdown: 2,
};

export function buildCriticalItems(
  emergencies: LiveMapEmergency[],
  devices: AdminGuardDevice[],
  shutdownAlerts: LiveMapShutdownAlert[] = []
): CriticalItem[] {
  const deviceMap = new Map(devices.map((device) => [device.id, device]));
  const emergencyDeviceIds = new Set<string>();
  const items: CriticalItem[] = [];

  for (const emergency of emergencies) {
    emergencyDeviceIds.add(emergency.device_id);
    const device = deviceMap.get(emergency.device_id);
    items.push({
      key: `emergency:${emergency.incident_id}`,
      kind: "emergency",
      incidentId: emergency.incident_id,
      deviceId: emergency.device_id,
      title: emergency.title || "Active Guard emergency",
      deviceLabel: emergency.device_label || deviceName(device),
      ownerLabel: ownerLabel(device),
      category: emergency.category,
      severity: "critical",
      status: emergency.status,
      note: emergency.note || "No operator note was provided.",
      occurredAt: emergency.occurred_at,
      caseFileStatus: emergency.case_file_status,
      emergencyContact: emergency.emergency_contact,
      device,
      photoUrl: mediaUrl(emergency.photo_url),
      photoCapturedAt: emergency.photo_captured_at ?? null,
      eventType: emergency.event_type ?? null,
    });
  }

  for (const alert of shutdownAlerts) {
    const device = deviceMap.get(alert.device_id);
    items.push({
      key: `shutdown:${alert.id}`,
      kind: "shutdown",
      incidentId: alert.incident_id || undefined,
      deviceId: alert.device_id,
      title: alert.title || "Device switched off while Guard was ON",
      deviceLabel: alert.device_label || deviceName(device),
      ownerLabel: alert.owner_label || ownerLabel(device),
      category: "forced_shutdown",
      severity: "critical",
      status: alert.event_type === "shutdown_alert" ? "device_reported" : "presence_lost",
      note: alert.note,
      occurredAt: alert.occurred_at,
      device,
      photoUrl: mediaUrl(alert.photo_url),
      photoCapturedAt: alert.photo_captured_at ?? null,
      eventType: alert.event_type,
    });
  }

  for (const device of devices) {
    if (!device.lockdown_active || emergencyDeviceIds.has(device.id)) continue;
    items.push({
      key: `lockdown:${device.id}`,
      kind: "lockdown",
      deviceId: device.id,
      title: "Device lockdown is active",
      deviceLabel: deviceName(device),
      ownerLabel: ownerLabel(device),
      category: "device_lockdown",
      severity: "critical",
      status: "lockdown_active",
      note: device.online
        ? "Persisted lockdown state from the latest Guard heartbeat."
        : "The device last reported lockdown while offline. The state remains active until the device syncs.",
      occurredAt: device.last_heartbeat_at || device.last_seen_at || "",
      device,
    });
  }

  return items.sort((a, b) => {
    const rank = CRITICAL_KIND_ORDER[a.kind] - CRITICAL_KIND_ORDER[b.kind];
    if (rank !== 0) return rank;
    return (normalizeDate(b.occurredAt)?.getTime() ?? 0) - (normalizeDate(a.occurredAt)?.getTime() ?? 0);
  });
}

export function incidentTone(status: string): string {
  switch (status) {
    case "active":
      return "border-danger/25 bg-danger-soft text-danger-fg";
    case "submitted_for_review":
      return "border-warning/25 bg-warning-soft text-warning-fg";
    case "under_review":
      return "border-info/25 bg-info-soft text-info-fg";
    case "additional_info_requested":
      return "border-warning/25 bg-warning-soft text-warning-fg";
    case "approved":
      return "border-success/25 bg-success-soft text-success-fg";
    case "rejected":
      return "border-danger/25 bg-danger-soft text-danger-fg";
    default:
      return "border-line bg-subtle text-muted";
  }
}

export function caseFileTone(status?: string | null): string {
  if (status === "ai_enhanced" || status === "ready" || status === "finalized") {
    return "border-success/25 bg-success-soft text-success-fg";
  }
  if (status === "on_device_draft" || status === "manual_draft" || status === "pending") {
    return "border-warning/25 bg-warning-soft text-warning-fg";
  }
  return "border-line bg-subtle text-muted";
}

export function commandTone(status: string): string {
  switch (status) {
    case "acknowledged":
      return "border-success/25 bg-success-soft text-success-fg";
    case "delivered":
      return "border-info/25 bg-info-soft text-info-fg";
    case "failed":
    case "expired":
      return "border-danger/25 bg-danger-soft text-danger-fg";
    case "rejected":
      return "border-warning/25 bg-warning-soft text-warning-fg";
    case "cancelled":
      return "border-line bg-subtle text-muted";
    default:
      return "border-warning/25 bg-warning-soft text-warning-fg";
  }
}

export function severityTone(severity: string): string {
  if (severity === "critical") return "border-danger/25 bg-danger-soft text-danger-fg";
  if (severity === "warning" || severity === "high") {
    return "border-warning/25 bg-warning-soft text-warning-fg";
  }
  if (severity === "info" || severity === "success" || severity === "low") {
    return "border-success/25 bg-success-soft text-success-fg";
  }
  return "border-line bg-subtle text-muted";
}

export type CommandName =
  | "request_checkin"
  | "request_location_ping"
  | "sync_now"
  | "engage_lockdown"
  | "end_lockdown"
  | "stop_siren";

export const COMMANDS: Record<
  CommandName,
  {
    label: string;
    shortLabel: string;
    description: string;
    adminOnly: boolean;
    destructive: boolean;
    confirmLabel: string;
    defaultReason: string;
  }
> = {
  request_checkin: {
    label: "Request check-in",
    shortLabel: "Check-in",
    description: "Ask the owner to confirm they are safe from the app.",
    adminOnly: false,
    destructive: false,
    confirmLabel: "Queue check-in",
    defaultReason: "Safety check requested by the operations team.",
  },
  request_location_ping: {
    label: "Request location ping",
    shortLabel: "Location",
    description: "Ask the device to report a fresh location on its next wake.",
    adminOnly: true,
    destructive: false,
    confirmLabel: "Queue location ping",
    defaultReason: "Fresh device location requested for an active investigation.",
  },
  sync_now: {
    label: "Request immediate sync",
    shortLabel: "Sync",
    description: "Wake the device and pull telemetry, commands, and Guard state.",
    adminOnly: true,
    destructive: false,
    confirmLabel: "Queue sync",
    defaultReason: "Immediate telemetry sync requested by an administrator.",
  },
  engage_lockdown: {
    label: "Engage remote lockdown",
    shortLabel: "Lockdown",
    description: "Lock the device screen and activate the Guard lockdown state.",
    adminOnly: true,
    destructive: true,
    confirmLabel: "Queue lockdown",
    defaultReason: "Remote lockdown requested after reviewing the active incident.",
  },
  end_lockdown: {
    label: "Release lockdown",
    shortLabel: "Unlock",
    description: "Clear the remote lockdown and release the device screen.",
    adminOnly: true,
    destructive: false,
    confirmLabel: "Queue unlock",
    defaultReason: "Lockdown reviewed; releasing the device at the operator's request.",
  },
  stop_siren: {
    label: "Stop siren",
    shortLabel: "Stop siren",
    description: "Silence the alarm without requiring the on-device PIN.",
    adminOnly: true,
    destructive: false,
    confirmLabel: "Queue siren stop",
    defaultReason: "Alarm acknowledged; silencing the siren from the admin console.",
  },
};

export function commandLabel(command: string): string {
  return COMMANDS[command as CommandName]?.label ?? humanize(command);
}

export function commandIsAdminOnly(command: string): boolean {
  return COMMANDS[command as CommandName]?.adminOnly ?? true;
}

export function commandDefaultReason(command: string): string {
  return COMMANDS[command as CommandName]?.defaultReason ?? "Administrator action.";
}

export function eligibleCommands(
  isAdmin: boolean,
  device?: AdminGuardDevice | null
): CommandName[] {
  if (!isAdmin) return ["request_checkin"];
  if (device?.lockdown_active) {
    return ["end_lockdown", "stop_siren", "request_checkin", "request_location_ping", "sync_now"];
  }
  return ["request_checkin", "request_location_ping", "sync_now", "engage_lockdown"];
}

export type AttentionItem = {
  id: string;
  severity: "critical" | "high" | "medium" | "low";
  title: string;
  detail: string;
  age?: string;
  actionLabel: string;
  action: () => void;
};

export function buildAttentionItems(args: {
  criticalItems: CriticalItem[];
  incidents: AdminIncident[];
  devices: AdminGuardDevice[];
  commands: GuardCommand[];
  onOpenEmergency: () => void;
  onOpenIncident: (incident: AdminIncident) => void;
  onOpenGuard: (deviceId: string) => void;
}): AttentionItem[] {
  const { criticalItems, incidents, devices, commands } = args;
  const criticalIncidentIds = new Set(
    criticalItems.map((item) => item.incidentId).filter(Boolean)
  );
  const items: AttentionItem[] = [];

  for (const item of criticalItems) {
    items.push({
      id: item.key,
      severity: "critical",
      title: item.kind === "lockdown" ? `Lockdown: ${item.deviceLabel}` : item.title,
      detail: `${item.kind === "lockdown" ? "Persisted device lockdown" : item.category.replace(/_/g, " ")} · ${item.ownerLabel}`,
      age: item.occurredAt ? elapsedLabel(item.occurredAt) : "time unknown",
      actionLabel: "Open response",
      action: args.onOpenEmergency,
    });
  }

  for (const incident of incidents) {
    if (criticalIncidentIds.has(incident.id)) continue;
    if (!["active", "additional_info_requested", "submitted_for_review"].includes(incident.status)) {
      continue;
    }
    items.push({
      id: `incident:${incident.id}`,
      severity: incident.status === "active" ? "high" : "medium",
      title: incident.title,
      detail: `${humanize(incident.status)} · ${
        incident.device_name || `${incident.device_brand || ""} ${incident.device_model || ""}`.trim() || "No device"
      }`,
      age: relativeTime(incident.occurred_at),
      actionLabel: "Review",
      action: () => args.onOpenIncident(incident),
    });
  }

  for (const device of devices) {
    if (device.lockdown_active) continue;
    if (!isStaleArmedDevice(device)) continue;
    items.push({
      id: `device:${device.id}`,
      severity: "medium",
      title: `Armed device ${device.online ? "is quiet" : "is offline"}`,
      detail: `${deviceName(device)} · last seen ${deviceSeenLabel(device)}`,
      age: deviceSeenLabel(device),
      actionLabel: "Open fleet",
      action: () => args.onOpenGuard(device.id),
    });
  }

  for (const command of commands) {
    if (!["failed", "expired", "rejected"].includes(command.status)) continue;
    items.push({
      id: `command:${command.id}`,
      severity: "medium",
      title: `${commandLabel(command.command)} ${command.status}`,
      detail: command.last_error || command.reason || "Guard command did not complete.",
      age: relativeTime(command.requested_at),
      actionLabel: "Review fleet",
      action: () => args.onOpenGuard(command.device_id),
    });
  }

  const rank: Record<AttentionItem["severity"], number> = {
    critical: 0,
    high: 1,
    medium: 2,
    low: 3,
  };
  return items
    .sort((a, b) => rank[a.severity] - rank[b.severity])
    .slice(0, 14);
}

export function commandDeliveryNotice(pollMinutes?: number | null): string {
  return `Delivery is immediate when push is configured. Otherwise the device picks this up on its next telemetry sync, up to ${
    pollMinutes ?? 15
  } minutes.`;
}
