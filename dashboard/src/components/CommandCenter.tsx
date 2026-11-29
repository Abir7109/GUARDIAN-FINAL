"use client";

import React, { useCallback, useEffect, useMemo, useState } from "react";
import {
  AlertTriangle,
  ArrowRight,
  Bot,
  BrainCircuit,
  CheckCircle2,
  Clock3,
  FileText,
  Gauge,
  RefreshCw,
  Search,
  ShieldAlert,
  Siren,
  Smartphone,
  Sparkles,
  Zap,
} from "lucide-react";
import {
  apiFetch,
  type AdminGuardDevice,
  type AdminGuardEvent,
  type AdminIncident,
  type AIBriefing,
  type AIMonitoring,
  type CaseFileListItem,
  type GuardCommand,
  type LiveMapResponse,
} from "@/lib/api";
import type { TabId } from "@/lib/navigation";

type Props = {
  incidents: AdminIncident[];
  guardDevices: AdminGuardDevice[];
  guardEvents: AdminGuardEvent[];
  caseFiles: CaseFileListItem[];
  monitoring: AIMonitoring | null;
  liveMap: LiveMapResponse | null;
  commands: GuardCommand[];
  token: string;
  onOpenIncident: (incident: AdminIncident) => void;
  onOpenCaseFile: (incidentId: string) => void;
  onNavigate: (tab: TabId) => void;
  onRefresh: () => void;
};

type RiskLevel = "critical" | "high" | "medium" | "low";

const REVIEW_STATUSES = new Set([
  "submitted_for_review",
  "under_review",
  "additional_info_requested",
]);

const STATUS_LABELS: Record<string, string> = {
  active: "Active emergency",
  submitted_for_review: "Submitted for review",
  under_review: "Under review",
  additional_info_requested: "Awaiting info",
  approved: "Approved",
  closed: "Closed",
  rejected: "Rejected",
};

const CATEGORY_WEIGHT: Record<string, number> = {
  snatching: 24,
  suspected_theft: 20,
  theft: 20,
  harassment: 18,
  fraud: 15,
  cyber: 13,
  missing_device: 14,
  other: 8,
};

const LEVEL_STYLE: Record<
  RiskLevel,
  { color: string; background: string; border: string; label: string }
> = {
  critical: {
    color: "#FB7185",
    background: "rgba(251,113,133,0.12)",
    border: "rgba(251,113,133,0.32)",
    label: "Critical",
  },
  high: {
    color: "#FB923C",
    background: "rgba(251,146,60,0.12)",
    border: "rgba(251,146,60,0.30)",
    label: "High",
  },
  medium: {
    color: "#FBBF24",
    background: "rgba(251,191,36,0.12)",
    border: "rgba(251,191,36,0.28)",
    label: "Medium",
  },
  low: {
    color: "#34D399",
    background: "rgba(52,211,153,0.10)",
    border: "rgba(52,211,153,0.24)",
    label: "Low",
  },
};

function pretty(value?: string) {
  if (!value) return "Unknown";
  return value.replace(/_/g, " ").replace(/\b\w/g, (char) => char.toUpperCase());
}

function hoursSince(iso?: string) {
  if (!iso) return 0;
  const value = new Date(iso).getTime();
  if (Number.isNaN(value)) return 0;
  return Math.max(0, (Date.now() - value) / 3_600_000);
}

function levelFor(score: number): RiskLevel {
  if (score >= 70) return "critical";
  if (score >= 48) return "high";
  if (score >= 26) return "medium";
  return "low";
}

function clamp(value: number, min: number, max: number) {
  return Math.min(max, Math.max(min, value));
}

type TriageItem = {
  incident: AdminIncident;
  file?: CaseFileListItem;
  score: number;
  level: RiskLevel;
  reasons: string[];
  action: string;
  ageHours: number;
};

type FleetRisk = {
  device: AdminGuardDevice;
  score: number;
  level: RiskLevel;
  flags: string[];
};

function buildTriage(incidents: AdminIncident[], caseFiles: CaseFileListItem[]): TriageItem[] {
  const fileByIncident = new Map(caseFiles.map((file) => [file.incident_id, file]));
  return incidents
    .filter((incident) => incident.status !== "closed" && incident.status !== "rejected")
    .map((incident) => {
      const file = fileByIncident.get(incident.id);
      const age = hoursSince(incident.occurred_at);
      let score = 0;
      const reasons: string[] = [];

      if (incident.status === "active") {
        score += 45;
        reasons.push("Active emergency");
      } else if (incident.status === "additional_info_requested") {
        score += 38;
        reasons.push("Waiting on owner information");
      } else if (incident.status === "under_review") {
        score += 32;
      } else if (incident.status === "submitted_for_review") {
        score += 30;
      } else if (incident.status === "approved") {
        score += 12;
      }

      const categoryScore = CATEGORY_WEIGHT[incident.category] ?? 10;
      score += categoryScore;
      reasons.push(pretty(incident.category));

      if (age >= 72) {
        score += 18;
        reasons.push(`${Math.floor(age)}h old`);
      } else if (age >= 24) {
        score += 12;
        reasons.push(`${Math.floor(age)}h old`);
      } else if (age >= 6) {
        score += 6;
      }

      const caseStatus = file?.case_file_status ?? incident.case_file_status;
      const hasCaseFile = Boolean(file) || Boolean(incident.has_case_file);
      if (!hasCaseFile) {
        score += 14;
        reasons.push("No GD draft");
      } else if (caseStatus === "on_device_draft") {
        score += 8;
        reasons.push("Draft not AI-enhanced");
      } else if (caseStatus === "manual_draft") {
        score += 4;
      } else if (caseStatus === "ai_enhanced") {
        score -= 5;
      }

      const missingFields = incident.missing_fields ?? [];
      if (missingFields.length > 0) {
        score += Math.min(12, missingFields.length * 3);
        reasons.push(`${missingFields.length} missing field(s)`);
      }
      if (!incident.ai_summary && REVIEW_STATUSES.has(incident.status)) {
        score += 4;
      }

      score = clamp(Math.round(score), 0, 100);

      let action = "Review incident";
      if (incident.status === "active") {
        action = hasCaseFile ? "Confirm emergency status" : "Generate GD case file";
      } else if (!hasCaseFile) {
        action = "Generate GD case file";
      } else if (missingFields.length > 0) {
        action = "Request missing information";
      } else if (incident.status === "approved") {
        action = "Prepare police filing pack";
      } else if (REVIEW_STATUSES.has(incident.status)) {
        action = "Review and decide";
      } else if (caseStatus === "ai_enhanced") {
        action = "Verify filing pack";
      }

      return {
        incident,
        file,
        score,
        level: levelFor(score),
        reasons: reasons.slice(0, 4),
        action,
        ageHours: age,
      };
    })
    .sort((a, b) => b.score - a.score);
}

function buildFleetRisk(devices: AdminGuardDevice[]): FleetRisk[] {
  return devices
    .map((device) => {
      let score = 0;
      const flags: string[] = [];

      if (device.armed && !device.online) {
        score += 36;
        flags.push("Armed but offline");
      } else if (!device.online) {
        score += 8;
        flags.push("Offline");
      }
      if (device.lockdown_active) {
        score += 30;
        flags.push("Lockdown active");
      }
      if (device.armed && !device.accessibility_enabled) {
        score += 20;
        flags.push("Power/volume shield off");
      }
      if (device.battery_percent != null && device.battery_percent <= 15) {
        score += 16;
        flags.push(`Battery ${device.battery_percent}%`);
      }
      if (device.armed && (device.location_age_seconds ?? 0) > 3600) {
        score += 12;
        flags.push("Location stale >1h");
      }
      if (device.pending_commands > 0) {
        score += 8;
        flags.push(`${device.pending_commands} pending command(s)`);
      }
      if (!device.secure_lock) {
        score += 8;
        flags.push("Secure lock off");
      }
      if (device.armed && !device.device_admin) {
        score += 6;
        flags.push("Device admin off");
      }

      score = clamp(Math.round(score), 0, 100);
      return { device, score, level: levelFor(score), flags: flags.slice(0, 4) };
    })
    .filter((item) => item.flags.length > 0)
    .sort((a, b) => b.score - a.score);
}

function ScoreRing({
  score,
  color,
  size = 48,
}: {
  score: number;
  color: string;
  size?: number;
}) {
  return (
    <div
      className="relative grid shrink-0 place-items-center rounded-full"
      style={{
        width: size,
        height: size,
        background: `conic-gradient(${color} ${clamp(score, 0, 100) * 3.6}deg, rgba(148,163,184,0.12) 0)`,
      }}
    >
      <div
        className="grid place-items-center rounded-full bg-[#0B1220] font-bold"
        style={{ width: size - 8, height: size - 8, color, fontSize: size * 0.3 }}
      >
        {Math.round(score)}
      </div>
    </div>
  );
}

function Metric({
  label,
  value,
  sub,
  color,
  icon,
}: {
  label: string;
  value: React.ReactNode;
  sub: string;
  color: string;
  icon: React.ReactNode;
}) {
  return (
    <div className="rounded-xl border border-white/[0.06] bg-[#0B1220]/70 p-3.5">
      <div className="flex items-center justify-between gap-2">
        <p className="text-[10px] font-semibold uppercase tracking-[0.12em] text-[#64748B]">
          {label}
        </p>
        <span style={{ color }}>{icon}</span>
      </div>
      <p className="mt-1.5 text-2xl font-bold" style={{ color }}>
        {value}
      </p>
      <p className="mt-0.5 truncate text-[10px] text-[#64748B]">{sub}</p>
    </div>
  );
}

export default function CommandCenter({
  incidents,
  guardDevices,
  guardEvents,
  caseFiles,
  monitoring,
  liveMap,
  commands,
  token,
  onOpenIncident,
  onOpenCaseFile,
  onNavigate,
  onRefresh,
}: Props) {
  const [query, setQuery] = useState("");
  const [queueFilter, setQueueFilter] = useState<"all" | "critical" | "review" | "missing_gd">(
    "all"
  );
  const [briefing, setBriefing] = useState<AIBriefing | null>(null);
  const [briefingLoading, setBriefingLoading] = useState(false);
  const [briefingError, setBriefingError] = useState("");

  const triage = useMemo(() => buildTriage(incidents, caseFiles), [incidents, caseFiles]);
  const fleetRisk = useMemo(() => buildFleetRisk(guardDevices), [guardDevices]);

  const critical = triage.filter((item) => item.level === "critical");
  const high = triage.filter((item) => item.level === "high");
  const reviewQueue = incidents.filter((incident) => REVIEW_STATUSES.has(incident.status));
  const overdue = reviewQueue.filter((incident) => hoursSince(incident.updated_at) >= 24);
  const armedOffline = guardDevices.filter((device) => device.armed && !device.online);
  const fleetCritical = fleetRisk.filter((item) => item.level === "critical");
  const missingDraft = triage.filter((item) => !item.file && !item.incident.has_case_file);
  const pendingCommands = commands.filter((command) => command.status === "pending");
  const emergencies = liveMap?.emergencies ?? [];

  const aiTotal = monitoring?.ai_stats.total_requests ?? 0;
  const aiFallbacks = monitoring?.ai_stats.fallback_requests ?? 0;
  const fallbackRate = aiTotal > 0 ? (aiFallbacks / aiTotal) * 100 : 0;
  const avgLatency = monitoring?.ai_stats.avg_latency_ms ?? 0;
  const criticalEvents24h = guardEvents.filter(
    (event) => event.severity === "critical" && hoursSince(event.occurred_at) <= 24
  ).length;

  const opsRisk = Math.round(
    Math.min(
      100,
      critical.length * 12 +
        high.length * 5 +
        overdue.length * 6 +
        fleetCritical.length * 7 +
        (fallbackRate > 40 ? 10 : 0)
    )
  );
  const readiness = 100 - opsRisk;
  const readinessColor =
    readiness >= 75 ? "#34D399" : readiness >= 50 ? "#FBBF24" : readiness >= 30 ? "#FB923C" : "#FB7185";

  const aging = useMemo(() => {
    const buckets = [
      { label: "< 6h", count: 0, color: "#34D399" },
      { label: "6–24h", count: 0, color: "#22D3EE" },
      { label: "24–48h", count: 0, color: "#FBBF24" },
      { label: "48h+", count: 0, color: "#FB7185" },
    ];
    for (const incident of reviewQueue) {
      const age = hoursSince(incident.updated_at);
      const index = age >= 48 ? 3 : age >= 24 ? 2 : age >= 6 ? 1 : 0;
      buckets[index].count += 1;
    }
    return buckets;
  }, [reviewQueue]);

  const insights = useMemo(() => {
    const items: Array<{ tone: RiskLevel; text: string; tab?: TabId; action?: string }> = [];
    if (critical.length > 0) {
      items.push({
        tone: "critical",
        text: `${critical.length} incident(s) are in the critical-risk band and need an owner decision.`,
        tab: "incidents",
        action: "Open review",
      });
    }
    if (overdue.length > 0) {
      items.push({
        tone: "high",
        text: `${overdue.length} review item(s) have been idle for more than 24 hours.`,
        tab: "incidents",
        action: "Clear queue",
      });
    }
    if (armedOffline.length > 0) {
      items.push({
        tone: "high",
        text: `${armedOffline.length} armed device(s) are offline — confirm the owner still has control.`,
        tab: "guard",
        action: "Inspect fleet",
      });
    }
    if (missingDraft.length > 0) {
      items.push({
        tone: "medium",
        text: `${missingDraft.length} open incident(s) have no GD draft yet.`,
        tab: "casefiles",
        action: "Open case files",
      });
    }
    if (fallbackRate > 30 && aiTotal > 0) {
      items.push({
        tone: "medium",
        text: `AI fallback rate is ${fallbackRate.toFixed(0)}% — verify provider keys and quotas.`,
        tab: "monitoring",
        action: "AI monitor",
      });
    }
    if (pendingCommands.length > 0) {
      items.push({
        tone: "low",
        text: `${pendingCommands.length} Guard command(s) are waiting for device acknowledgement.`,
        tab: "guard",
        action: "View commands",
      });
    }
    if (items.length === 0) {
      items.push({
        tone: "low",
        text: "No elevated operational signals. Continue normal review cadence.",
      });
    }
    return items.slice(0, 6);
  }, [critical, overdue, armedOffline, missingDraft, fallbackRate, aiTotal, pendingCommands]);

  const topCategory = useMemo(() => {
    const counts = new Map<string, number>();
    for (const incident of incidents) {
      counts.set(incident.category, (counts.get(incident.category) ?? 0) + 1);
    }
    return [...counts.entries()].sort((a, b) => b[1] - a[1])[0]?.[0];
  }, [incidents]);

  const localBriefing = useMemo(() => {
    const pieces = [
      `${incidents.length} incidents are in scope, with ${reviewQueue.length} awaiting review and ${overdue.length} older than 24 hours.`,
      `${critical.length} critical-risk and ${high.length} high-risk item(s) are queued for triage.`,
      `Guard fleet: ${guardDevices.length} registered, ${armedOffline.length} armed-but-offline, ${fleetCritical.length} critical risk.`,
      `AI layer: ${aiTotal} request(s), ${fallbackRate.toFixed(0)}% fallback, ${Math.round(avgLatency)}ms average latency.`,
      topCategory ? `Top category: ${pretty(topCategory)}.` : "",
      "Recommended next action: clear critical triage items, then confirm GD drafts for active emergencies.",
    ];
    return pieces.filter(Boolean).join(" ");
  }, [
    incidents.length,
    reviewQueue.length,
    overdue.length,
    critical.length,
    high.length,
    guardDevices.length,
    armedOffline.length,
    fleetCritical.length,
    aiTotal,
    fallbackRate,
    avgLatency,
    topCategory,
  ]);

  const loadBriefing = useCallback(async () => {
    if (!token) return;
    setBriefingLoading(true);
    setBriefingError("");
    try {
      const data = await apiFetch<AIBriefing>("/admin/ai/briefing", {}, token);
      setBriefing(data);
    } catch (err) {
      setBriefingError(
        err instanceof Error
          ? `${err.message} Showing the deterministic operations briefing instead.`
          : "AI briefing unavailable. Showing deterministic briefing."
      );
    } finally {
      setBriefingLoading(false);
    }
  }, [token]);

  useEffect(() => {
    setBriefing(null);
  }, [token]);

  const filteredTriage = useMemo(() => {
    const needle = query.trim().toLowerCase();
    return triage.filter((item) => {
      if (queueFilter === "critical" && item.level !== "critical") return false;
      if (queueFilter === "review" && !REVIEW_STATUSES.has(item.incident.status)) return false;
      if (queueFilter === "missing_gd" && (item.file || item.incident.has_case_file)) return false;
      if (!needle) return true;
      const haystack = [
        item.incident.title,
        item.incident.category,
        item.incident.device_name,
        item.incident.imei_masked,
        item.incident.status,
      ]
        .filter(Boolean)
        .join(" ")
        .toLowerCase();
      return haystack.includes(needle);
    });
  }, [triage, query, queueFilter]);

  return (
    <div className="space-y-5">
      <section className="panel ai-glow overflow-hidden p-5 md:p-6">
        <div className="flex flex-wrap items-start justify-between gap-4">
          <div className="max-w-2xl">
            <div className="flex items-center gap-2">
              <span className="badge border-[#34D399]/30 bg-[#34D399]/10 text-[#A7F3D0]">
                <BrainCircuit className="h-3 w-3" /> AI operations intelligence
              </span>
              <span className="badge">
                <span className="h-1.5 w-1.5 rounded-full bg-[#34D399]" /> live
              </span>
            </div>
            <h2 className="mt-3 text-xl font-bold tracking-tight">
              Mission control for incidents, fleet risk, and AI health
            </h2>
            <p className="mt-1 text-xs leading-relaxed text-[#94A3B8]">
              Risk-ranked triage, fleet anomaly detection, SLA aging, and deterministic guidance —
              computed from the live dashboard data on every refresh.
            </p>
          </div>
          <div className="flex flex-wrap gap-2">
            <button
              onClick={loadBriefing}
              disabled={briefingLoading}
              className="btn-primary px-4 py-2 text-xs disabled:opacity-60"
            >
              {briefingLoading ? (
                <RefreshCw className="h-3.5 w-3.5 animate-spin" />
              ) : (
                <Sparkles className="h-3.5 w-3.5" />
              )}
              Generate AI briefing
            </button>
            <button onClick={onRefresh} className="btn-ghost px-4 py-2 text-xs">
              <RefreshCw className="h-3.5 w-3.5" /> Refresh data
            </button>
          </div>
        </div>

        <div className="mt-5 grid gap-3 sm:grid-cols-2 xl:grid-cols-5">
          <Metric
            label="Critical triage"
            value={critical.length}
            sub={`${high.length} high-risk item(s)`}
            color="#FB7185"
            icon={<Siren className="h-4 w-4" />}
          />
          <Metric
            label="SLA breaches"
            value={overdue.length}
            sub={`${reviewQueue.length} awaiting review`}
            color="#FBBF24"
            icon={<Clock3 className="h-4 w-4" />}
          />
          <Metric
            label="Fleet at risk"
            value={fleetCritical.length}
            sub={`${armedOffline.length} armed but offline`}
            color="#FB923C"
            icon={<Smartphone className="h-4 w-4" />}
          />
          <Metric
            label="Missing GD draft"
            value={missingDraft.length}
            sub={`${caseFiles.length} case file(s) available`}
            color="#22D3EE"
            icon={<FileText className="h-4 w-4" />}
          />
          <Metric
            label="AI fallback"
            value={`${fallbackRate.toFixed(0)}%`}
            sub={`${Math.round(avgLatency)}ms avg latency`}
            color={fallbackRate > 40 ? "#FB7185" : "#34D399"}
            icon={<Bot className="h-4 w-4" />}
          />
        </div>
      </section>

      {emergencies.length > 0 && (
        <section className="rounded-2xl border border-red-500/40 bg-red-500/[0.07] p-4">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-3">
              <span className="relative flex h-2.5 w-2.5">
                <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-red-400 opacity-75" />
                <span className="relative inline-flex h-2.5 w-2.5 rounded-full bg-red-500" />
              </span>
              <div>
                <p className="text-sm font-semibold text-red-100">
                  {emergencies.length} live emergency signal(s)
                </p>
                <p className="text-[11px] text-red-200/70">
                  {emergencies
                    .slice(0, 3)
                    .map((emergency) => `${emergency.title} (${emergency.device_label || "device"})`)
                    .join(" • ")}
                </p>
              </div>
            </div>
            <button
              onClick={() => onNavigate("live")}
              className="rounded-lg border border-red-400/40 bg-red-500/20 px-3 py-1.5 text-xs font-semibold text-red-100 hover:bg-red-500/30"
            >
              Open live map
            </button>
          </div>
        </section>
      )}

      <div className="grid gap-5 xl:grid-cols-[1.55fr_1fr]">
        <section className="panel p-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h3 className="flex items-center gap-2 text-sm font-semibold">
                <Zap className="h-4 w-4 text-[#34D399]" /> Smart triage queue
              </h3>
              <p className="mt-0.5 text-[11px] text-[#64748B]">
                Ranked by status, category, age, GD readiness, and missing information.
              </p>
            </div>
            <span className="badge">{filteredTriage.length} item(s)</span>
          </div>

          <div className="mt-4 flex flex-wrap items-center gap-2">
            <div className="relative min-w-[180px] flex-1">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-[#64748B]" />
              <input
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                placeholder="Search title, category, device, IMEI…"
                className="field w-full py-2 pl-9 pr-3 text-xs"
              />
            </div>
            {(
              [
                ["all", "All"],
                ["critical", "Critical"],
                ["review", "Review"],
                ["missing_gd", "No GD"],
              ] as const
            ).map(([value, label]) => (
              <button
                key={value}
                onClick={() => setQueueFilter(value)}
                className={`rounded-lg px-2.5 py-1.5 text-[11px] font-medium transition ${
                  queueFilter === value
                    ? "bg-[#34D399]/15 text-[#34D399]"
                    : "bg-white/[0.04] text-[#94A3B8] hover:bg-white/[0.07]"
                }`}
              >
                {label}
              </button>
            ))}
          </div>

          <div className="mt-4 space-y-2.5">
            {filteredTriage.length === 0 ? (
              <div className="rounded-xl border border-white/[0.06] bg-white/[0.02] p-6 text-center text-xs text-[#64748B]">
                No incidents match this triage filter.
              </div>
            ) : (
              filteredTriage.slice(0, 8).map((item) => {
                const tone = LEVEL_STYLE[item.level];
                return (
                  <div
                    key={item.incident.id}
                    className="rounded-xl border border-white/[0.06] bg-[#0B1220]/70 p-3.5 transition hover:border-[#34D399]/25"
                  >
                    <div className="flex items-start gap-3">
                      <ScoreRing score={item.score} color={tone.color} />
                      <div className="min-w-0 flex-1">
                        <div className="flex flex-wrap items-center gap-2">
                          <p className="truncate text-sm font-semibold text-[#F8FAFC]">
                            {item.incident.title}
                          </p>
                          <span
                            className="rounded-full border px-2 py-0.5 text-[10px] font-semibold"
                            style={{
                              color: tone.color,
                              background: tone.background,
                              borderColor: tone.border,
                            }}
                          >
                            {tone.label}
                          </span>
                          <span className="badge">{pretty(item.incident.status)}</span>
                        </div>
                        <div className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-[10px] text-[#64748B]">
                          <span>{pretty(item.incident.category)}</span>
                          {item.incident.device_name && <span>{item.incident.device_name}</span>}
                          <span>{item.ageHours >= 1 ? `${Math.floor(item.ageHours)}h old` : "new"}</span>
                          {item.file && <span>GD v{item.file.version}</span>}
                        </div>
                        <div className="mt-2 flex flex-wrap gap-1.5">
                          {item.reasons.map((reason) => (
                            <span
                              key={reason}
                              className="rounded-md bg-white/[0.04] px-1.5 py-0.5 text-[10px] text-[#94A3B8]"
                            >
                              {reason}
                            </span>
                          ))}
                        </div>
                        <div className="mt-2.5 flex flex-wrap items-center justify-between gap-2">
                          <p className="text-[11px] text-[#A7F3D0]">
                            <ArrowRight className="mr-1 inline h-3 w-3" />
                            {item.action}
                          </p>
                          <div className="flex gap-1.5">
                            <button
                              onClick={() => onOpenIncident(item.incident)}
                              className="rounded-lg border border-white/[0.08] px-2.5 py-1 text-[11px] text-[#F8FAFC] hover:border-[#34D399]/40"
                            >
                              Review
                            </button>
                            <button
                              onClick={() => onOpenCaseFile(item.incident.id)}
                              className="rounded-lg border border-[#34D399]/30 bg-[#34D399]/10 px-2.5 py-1 text-[11px] font-medium text-[#34D399] hover:bg-[#34D399]/15"
                            >
                              Case file
                            </button>
                          </div>
                        </div>
                      </div>
                    </div>
                  </div>
                );
              })
            )}
          </div>
        </section>

        <div className="space-y-5">
          <section className="panel p-5">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h3 className="flex items-center gap-2 text-sm font-semibold">
                  <Gauge className="h-4 w-4 text-[#22D3EE]" /> Operational readiness
                </h3>
                <p className="mt-0.5 text-[11px] text-[#64748B]">
                  Composite of triage, SLA, fleet, and AI signals.
                </p>
              </div>
              <ScoreRing score={readiness} color={readinessColor} size={62} />
            </div>
            <div className="mt-4 space-y-2.5">
              {[
                {
                  label: "Incident pressure",
                  value: clamp(critical.length * 12 + high.length * 5, 0, 100),
                  color: "#FB7185",
                },
                {
                  label: "SLA aging",
                  value: clamp(overdue.length * 12, 0, 100),
                  color: "#FBBF24",
                },
                {
                  label: "Fleet risk",
                  value: clamp(fleetCritical.length * 14, 0, 100),
                  color: "#FB923C",
                },
                {
                  label: "AI fallback load",
                  value: clamp(fallbackRate, 0, 100),
                  color: "#22D3EE",
                },
              ].map((row) => (
                <div key={row.label}>
                  <div className="flex items-center justify-between text-[10px]">
                    <span className="text-[#94A3B8]">{row.label}</span>
                    <span style={{ color: row.color }}>{Math.round(row.value)}%</span>
                  </div>
                  <div className="mt-1 h-1.5 overflow-hidden rounded-full bg-white/[0.05]">
                    <div
                      className="h-full rounded-full"
                      style={{ width: `${row.value}%`, background: row.color }}
                    />
                  </div>
                </div>
              ))}
            </div>
            <div className="mt-4 rounded-xl border border-white/[0.06] bg-white/[0.02] p-3 text-[11px] text-[#94A3B8]">
              <p className="font-medium text-[#F8FAFC]">AI layer</p>
              <p className="mt-1">
                {monitoring?.llm_config.groq_configured || monitoring?.llm_config.gemini_configured
                  ? `Providers configured: ${[
                      monitoring?.llm_config.groq_configured ? "Groq" : "",
                      monitoring?.llm_config.gemini_configured ? "Gemini" : "",
                    ]
                      .filter(Boolean)
                      .join(" + ")}`
                  : "No live provider key detected — deterministic fallback is active."}
              </p>
              <p className="mt-1">
                {aiTotal} request(s) • {aiFallbacks} fallback(s) • {criticalEvents24h} critical
                guard event(s) in 24h
              </p>
            </div>
          </section>

          <section className="panel p-5">
            <h3 className="flex items-center gap-2 text-sm font-semibold">
              <Clock3 className="h-4 w-4 text-[#FBBF24]" /> Review SLA aging
            </h3>
            <div className="mt-4 space-y-3">
              {aging.map((bucket) => {
                const max = Math.max(1, ...aging.map((entry) => entry.count));
                return (
                  <div key={bucket.label}>
                    <div className="flex items-center justify-between text-[11px]">
                      <span className="text-[#94A3B8]">{bucket.label}</span>
                      <span style={{ color: bucket.color }}>{bucket.count}</span>
                    </div>
                    <div className="mt-1 h-2 overflow-hidden rounded-full bg-white/[0.05]">
                      <div
                        className="h-full rounded-full transition-all"
                        style={{
                          width: `${(bucket.count / max) * 100}%`,
                          background: bucket.color,
                        }}
                      />
                    </div>
                  </div>
                );
              })}
            </div>
            <button
              onClick={() => onNavigate("incidents")}
              className="mt-4 flex w-full items-center justify-center gap-1.5 rounded-xl border border-white/[0.06] bg-white/[0.02] py-2 text-[11px] text-[#94A3B8] hover:border-[#34D399]/30 hover:text-[#F8FAFC]"
            >
              Open review queue <ArrowRight className="h-3 w-3" />
            </button>
          </section>
        </div>
      </div>

      <div className="grid gap-5 xl:grid-cols-[1.55fr_1fr]">
        <section className="panel p-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h3 className="flex items-center gap-2 text-sm font-semibold">
                <ShieldAlert className="h-4 w-4 text-[#FB923C]" /> Fleet risk radar
              </h3>
              <p className="mt-0.5 text-[11px] text-[#64748B]">
                Armed-offline, degraded defence, stale location, battery, and command backlog.
              </p>
            </div>
            <button
              onClick={() => onNavigate("guard")}
              className="text-[11px] text-[#34D399] hover:underline"
            >
              Open fleet
            </button>
          </div>

          <div className="mt-4 grid gap-2.5 md:grid-cols-2">
            {fleetRisk.length === 0 ? (
              <div className="col-span-full rounded-xl border border-[#34D399]/20 bg-[#34D399]/[0.05] p-5 text-center text-xs text-[#A7F3D0]">
                <CheckCircle2 className="mx-auto mb-1.5 h-5 w-5" />
                No elevated fleet risk signals detected.
              </div>
            ) : (
              fleetRisk.slice(0, 6).map((item) => {
                const tone = LEVEL_STYLE[item.level];
                return (
                  <div
                    key={item.device.id}
                    className="rounded-xl border border-white/[0.06] bg-[#0B1220]/70 p-3.5"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <p className="truncate text-xs font-semibold text-[#F8FAFC]">
                          {item.device.label || item.device.model || "Android device"}
                        </p>
                        <p className="truncate text-[10px] text-[#64748B]">
                          {item.device.user_email || item.device.user_name || item.device.user_id}
                        </p>
                      </div>
                      <span
                        className="shrink-0 rounded-full border px-2 py-0.5 text-[10px] font-semibold"
                        style={{
                          color: tone.color,
                          background: tone.background,
                          borderColor: tone.border,
                        }}
                      >
                        {tone.label}
                      </span>
                    </div>
                    <div className="mt-2 flex flex-wrap gap-1.5">
                      {item.flags.map((flag) => (
                        <span
                          key={flag}
                          className="rounded-md bg-white/[0.04] px-1.5 py-0.5 text-[10px] text-[#94A3B8]"
                        >
                          {flag}
                        </span>
                      ))}
                    </div>
                    <div className="mt-2 flex items-center justify-between text-[10px] text-[#64748B]">
                      <span>{item.device.online ? "Online" : "Offline"}</span>
                      <span>
                        {item.device.seconds_since_seen != null
                          ? `seen ${Math.max(0, Math.floor(item.device.seconds_since_seen / 60))}m ago`
                          : "never seen"}
                      </span>
                    </div>
                  </div>
                );
              })
            )}
          </div>
        </section>

        <section className="panel p-5">
          <h3 className="flex items-center gap-2 text-sm font-semibold">
            <Sparkles className="h-4 w-4 text-[#34D399]" /> AI ops insights
          </h3>
          <p className="mt-0.5 text-[11px] text-[#64748B]">
            Deterministic recommendations from current operational signals.
          </p>
          <div className="mt-4 space-y-2">
            {insights.map((insight) => {
              const tone = LEVEL_STYLE[insight.tone];
              return (
                <div
                  key={insight.text}
                  className="rounded-xl border border-white/[0.06] bg-white/[0.02] p-3"
                >
                  <div className="flex items-start gap-2">
                    <AlertTriangle className="mt-0.5 h-3.5 w-3.5 shrink-0" style={{ color: tone.color }} />
                    <div className="min-w-0 flex-1">
                      <p className="text-[11px] leading-relaxed text-[#CBD5E1]">{insight.text}</p>
                      {insight.tab && (
                        <button
                          onClick={() => onNavigate(insight.tab!)}
                          className="mt-1.5 text-[10px] font-medium text-[#34D399] hover:underline"
                        >
                          {insight.action || "Open"} <ArrowRight className="inline h-2.5 w-2.5" />
                        </button>
                      )}
                    </div>
                  </div>
                </div>
              );
            })}
          </div>
        </section>
      </div>

      <section className="panel p-5">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div>
            <h3 className="flex items-center gap-2 text-sm font-semibold">
              <Bot className="h-4 w-4 text-[#22D3EE]" /> AI operations briefing
            </h3>
            <p className="mt-0.5 text-[11px] text-[#64748B]">
              LLM narrative grounded in live counts; deterministic fallback is always available.
            </p>
          </div>
          <div className="flex flex-wrap items-center gap-2">
            {briefing && (
              <span className="badge">
                {briefing.used_fallback ? "deterministic" : `${briefing.provider_used} live`}
              </span>
            )}
            <button
              onClick={loadBriefing}
              disabled={briefingLoading}
              className="btn-ghost px-3 py-1.5 text-[11px] disabled:opacity-60"
            >
              <RefreshCw className={`h-3 w-3 ${briefingLoading ? "animate-spin" : ""}`} />
              {briefing ? "Regenerate" : "Generate"}
            </button>
          </div>
        </div>
        {briefingError && (
          <p className="mt-3 rounded-lg border border-amber-500/20 bg-amber-500/[0.06] p-2.5 text-[11px] text-amber-200/80">
            {briefingError}
          </p>
        )}
        <p className="mt-3 text-sm leading-relaxed text-[#CBD5E1]">
          {briefing?.briefing || localBriefing}
        </p>
        {briefing && (
          <p className="mt-2 text-[10px] text-[#64748B]">
            Model: {briefing.model_used} • Generated {new Date(briefing.generated_at).toLocaleString()}
          </p>
        )}
      </section>
    </div>
  );
}
