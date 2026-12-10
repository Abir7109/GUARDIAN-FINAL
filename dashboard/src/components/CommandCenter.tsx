"use client";

import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import {
  ArrowRight,
  Bot,
  BrainCircuit,
  Check,
  CheckCircle2,
  Clock3,
  Copy,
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
    color: "#B55858",
    background: "rgba(251,113,133,0.12)",
    border: "rgba(251,113,133,0.32)",
    label: "Critical",
  },
  high: {
    color: "#B8764C",
    background: "rgba(251,146,60,0.12)",
    border: "rgba(251,146,60,0.30)",
    label: "High",
  },
  medium: {
    color: "#B58A42",
    background: "rgba(251,191,36,0.12)",
    border: "rgba(251,191,36,0.28)",
    label: "Medium",
  },
  low: {
    color: "#5F7562",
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
        className="grid place-items-center rounded-full bg-white/65 font-bold"
        style={{ width: size - 8, height: size - 8, color, fontSize: size * 0.3 }}
      >
        {Math.round(score)}
      </div>
    </div>
  );
}

function StatChip({
  label,
  value,
  sub,
  color,
  icon,
  onClick,
  title,
}: {
  label: string;
  value: React.ReactNode;
  sub: string;
  color: string;
  icon: React.ReactNode;
  onClick: () => void;
  title: string;
}) {
  return (
    <button
      type="button"
      onClick={onClick}
      title={title}
      className="flex w-full items-center gap-2.5 rounded-xl border border-[#1F2421]/[0.08] bg-white/55 px-3 py-2 text-left transition hover:border-[#5F7562]/35 hover:bg-white/80"
    >
      <span
        className="grid h-8 w-8 shrink-0 place-items-center rounded-lg border"
        style={{ color, background: `${color}14`, borderColor: `${color}2e` }}
      >
        {icon}
      </span>
      <span className="min-w-0 flex-1">
        <span className="block truncate text-[9px] font-semibold uppercase tracking-[0.12em] text-[#78817B]">
          {label}
        </span>
        <span className="block truncate text-[10px] text-[#78817B]">{sub}</span>
      </span>
      <span className="text-lg font-bold tabular-nums" style={{ color }}>
        {value}
      </span>
    </button>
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
  const [copied, setCopied] = useState(false);
  const briefingRef = useRef<HTMLElement>(null);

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
    readiness >= 75 ? "#5F7562" : readiness >= 50 ? "#B58A42" : readiness >= 30 ? "#B8764C" : "#B55858";

  const aging = useMemo(() => {
    const buckets = [
      { label: "< 6h", count: 0, color: "#5F7562" },
      { label: "6–24h", count: 0, color: "#7A8569" },
      { label: "24–48h", count: 0, color: "#B58A42" },
      { label: "48h+", count: 0, color: "#B55858" },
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
      window.requestAnimationFrame(() =>
        briefingRef.current?.scrollIntoView({ behavior: "smooth", block: "nearest" })
      );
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

  const copyBriefing = useCallback(async () => {
    try {
      await navigator.clipboard.writeText(briefing?.briefing || localBriefing);
      setCopied(true);
      window.setTimeout(() => setCopied(false), 1600);
    } catch {
      // Clipboard unavailable (e.g., non-secure context).
    }
  }, [briefing, localBriefing]);

  const focusQueue = useCallback((filter: "all" | "critical" | "review" | "missing_gd") => {
    setQueueFilter(filter);
    window.requestAnimationFrame(() =>
      document.getElementById("cc-queue")?.scrollIntoView({ behavior: "smooth", block: "start" })
    );
  }, []);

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
      <section className="panel ai-glow overflow-hidden p-5">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="min-w-0">
            <div className="flex flex-wrap items-center gap-2">
              <span className="badge border-[#5F7562]/30 bg-[#5F7562]/12 text-[#4E6351]">
                <BrainCircuit className="h-3 w-3" /> AI command center
              </span>
              <span className="badge">
                <span className="h-1.5 w-1.5 rounded-full bg-[#5F7562]" /> live
              </span>
            </div>
            <h2 className="mt-2 text-lg font-bold tracking-tight">What needs attention now</h2>
            <p className="mt-0.5 max-w-3xl text-xs leading-relaxed text-[#5F6862]">
              {critical.length > 0 || overdue.length > 0 || armedOffline.length > 0
                ? `${critical.length} critical item(s), ${overdue.length} aged review(s), and ${armedOffline.length} armed-offline device(s) top the board. Work the queue, then generate a briefing for the narrative.`
                : `All clear — ${reviewQueue.length} item(s) in review, ${fleetRisk.length} fleet flag(s), and ${pendingCommands.length} pending command(s).`}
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
              {briefingLoading ? "Generating…" : "Generate briefing"}
            </button>
            <button onClick={onRefresh} className="btn-ghost px-4 py-2 text-xs">
              <RefreshCw className="h-3.5 w-3.5" /> Refresh
            </button>
          </div>
        </div>

        <div className="mt-4 grid gap-2 sm:grid-cols-2 xl:grid-cols-5">
          <StatChip
            label="Critical triage"
            value={critical.length}
            sub={`${high.length} high risk`}
            color="#B55858"
            icon={<Siren className="h-4 w-4" />}
            onClick={() => focusQueue("critical")}
            title="Show critical items in the priority queue"
          />
          <StatChip
            label="SLA breaches"
            value={overdue.length}
            sub={`${reviewQueue.length} awaiting review`}
            color="#B58A42"
            icon={<Clock3 className="h-4 w-4" />}
            onClick={() => onNavigate("incidents")}
            title="Open the review queue"
          />
          <StatChip
            label="Fleet at risk"
            value={fleetCritical.length}
            sub={`${armedOffline.length} armed offline`}
            color="#B8764C"
            icon={<Smartphone className="h-4 w-4" />}
            onClick={() => onNavigate("guard")}
            title="Open fleet command"
          />
          <StatChip
            label="Missing GD draft"
            value={missingDraft.length}
            sub={`${caseFiles.length} file(s) ready`}
            color="#7A8569"
            icon={<FileText className="h-4 w-4" />}
            onClick={() => focusQueue("missing_gd")}
            title="Show incidents without a GD draft"
          />
          <StatChip
            label="AI fallback"
            value={`${fallbackRate.toFixed(0)}%`}
            sub={`${Math.round(avgLatency)}ms latency`}
            color={fallbackRate > 40 ? "#B55858" : "#5F7562"}
            icon={<Bot className="h-4 w-4" />}
            onClick={() => onNavigate("monitoring")}
            title="Open AI monitoring"
          />
        </div>
      </section>

      {emergencies.length > 0 && (
        <section className="rounded-2xl border border-[#B94444]/35 bg-[#FDF3F3]/85 p-3.5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div className="flex items-center gap-3">
              <span className="relative flex h-2.5 w-2.5">
                <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-[#B94444]/60" />
                <span className="relative inline-flex h-2.5 w-2.5 rounded-full bg-[#B94444]" />
              </span>
              <div>
                <p className="text-sm font-semibold text-[#7A2727]">
                  {emergencies.length} live emergency signal(s)
                </p>
                <p className="text-[11px] text-[#8C4A4A]">
                  {emergencies
                    .slice(0, 3)
                    .map((emergency) => `${emergency.title} (${emergency.device_label || "device"})`)
                    .join(" • ")}
                </p>
              </div>
            </div>
            <button
              onClick={() => onNavigate("live")}
              className="rounded-lg border border-[#B94444]/40 bg-[#B94444]/10 px-3 py-1.5 text-xs font-semibold text-[#7A2727] transition hover:bg-[#B94444]/20"
            >
              Open live map
            </button>
          </div>
        </section>
      )}

      <div className="grid items-start gap-5 xl:grid-cols-[1.55fr_1fr]">
        <section id="cc-queue" className="panel scroll-mt-24 p-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h3 className="flex items-center gap-2 text-sm font-semibold">
                <Zap className="h-4 w-4 text-[#4E6351]" /> Priority queue
              </h3>
              <p className="mt-0.5 text-[11px] text-[#78817B]">
                Ranked by status, category, age, GD readiness, and missing information.
              </p>
            </div>
            <span className="badge">{filteredTriage.length} open</span>
          </div>

          <div className="mt-3 flex flex-wrap items-center gap-2">
            <div className="relative min-w-[180px] flex-1">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-3.5 w-3.5 -translate-y-1/2 text-[#78817B]" />
              <input
                value={query}
                onChange={(event) => setQuery(event.target.value)}
                placeholder="Search title, category, device, IMEI…"
                className="field w-full py-2 pl-9 pr-3 text-xs"
              />
            </div>
            <div className="flex rounded-lg border border-[#1F2421]/[0.08] bg-white/55 p-0.5">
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
                  className={`rounded-md px-2.5 py-1.5 text-[11px] font-medium transition ${
                    queueFilter === value
                      ? "bg-[#5F7562] text-white shadow-sm"
                      : "text-[#5F6862] hover:bg-white/80"
                  }`}
                >
                  {label}
                </button>
              ))}
            </div>
          </div>

          <div className="mt-3 space-y-2">
            {filteredTriage.length === 0 ? (
              <div className="rounded-xl border border-[#1F2421]/[0.08] bg-white/45 p-6 text-center text-xs text-[#78817B]">
                No incidents match this triage filter.
              </div>
            ) : (
              filteredTriage.slice(0, 8).map((item) => {
                const tone = LEVEL_STYLE[item.level];
                return (
                  <div
                    key={item.incident.id}
                    className="rounded-xl border border-[#1F2421]/[0.08] bg-white/60 p-3.5 transition hover:border-[#5F7562]/25"
                  >
                    <div className="flex items-start gap-3">
                      <ScoreRing score={item.score} color={tone.color} />
                      <div className="min-w-0 flex-1">
                        <div className="flex flex-wrap items-center gap-2">
                          <p className="truncate text-sm font-semibold text-[#1F2421]">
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
                        <div className="mt-1 flex flex-wrap items-center gap-x-3 gap-y-1 text-[10px] text-[#78817B]">
                          <span>{pretty(item.incident.category)}</span>
                          {item.incident.device_name && <span>{item.incident.device_name}</span>}
                          <span>{item.ageHours >= 1 ? `${Math.floor(item.ageHours)}h old` : "new"}</span>
                          {item.file && <span>GD v{item.file.version}</span>}
                        </div>
                        <div className="mt-2 flex flex-wrap gap-1.5">
                          {item.reasons.map((reason) => (
                            <span
                              key={reason}
                              className="rounded-md bg-white/60 px-1.5 py-0.5 text-[10px] text-[#5F6862]"
                            >
                              {reason}
                            </span>
                          ))}
                        </div>
                        <div className="mt-2.5 flex flex-wrap items-center justify-between gap-2">
                          <p className="text-[11px] text-[#4E6351]">
                            <ArrowRight className="mr-1 inline h-3 w-3" />
                            {item.action}
                          </p>
                          <div className="flex gap-1.5">
                            <button
                              onClick={() => onOpenIncident(item.incident)}
                              className="rounded-lg border border-[#1F2421]/[0.09] px-2.5 py-1 text-[11px] text-[#1F2421] hover:border-[#5F7562]/40"
                            >
                              Review
                            </button>
                            <button
                              onClick={() => onOpenCaseFile(item.incident.id)}
                              className="rounded-lg border border-[#5F7562]/30 bg-[#5F7562]/12 px-2.5 py-1 text-[11px] font-medium text-[#4E6351] hover:bg-[#5F7562]/15"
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
          <button
            onClick={() => onNavigate("incidents")}
            className="mt-3 flex w-full items-center justify-center gap-1.5 rounded-xl border border-[#1F2421]/[0.08] bg-white/55 py-2 text-[11px] font-medium text-[#5F6862] transition hover:border-[#5F7562]/30 hover:text-[#1F2421]"
          >
            Open full review queue <ArrowRight className="h-3 w-3" />
          </button>
        </section>

        <div className="space-y-5">
          <section ref={briefingRef} className="panel scroll-mt-24 p-5">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <h3 className="flex items-center gap-2 text-sm font-semibold">
                <Sparkles className="h-4 w-4 text-[#4E6351]" /> AI briefing
              </h3>
              <div className="flex items-center gap-1.5">
                {briefing && (
                  <span className="badge">
                    {briefing.used_fallback ? "deterministic" : `${briefing.provider_used} live`}
                  </span>
                )}
                <button
                  onClick={copyBriefing}
                  title="Copy briefing"
                  className="grid h-7 w-7 place-items-center rounded-lg border border-[#1F2421]/[0.08] bg-white/55 text-[#5F6862] transition hover:border-[#5F7562]/30 hover:text-[#1F2421]"
                >
                  {copied ? (
                    <Check className="h-3.5 w-3.5 text-[#4E6351]" />
                  ) : (
                    <Copy className="h-3.5 w-3.5" />
                  )}
                </button>
              </div>
            </div>
            {briefingError && (
              <p className="mt-2.5 rounded-lg border border-[#B58A42]/25 bg-[#B58A42]/[0.08] p-2.5 text-[11px] text-[#8C6226]">
                {briefingError}
              </p>
            )}
            <p className="mt-2.5 max-h-64 overflow-y-auto whitespace-pre-wrap pr-1 text-[13px] leading-relaxed text-[#2C322E]">
              {briefing?.briefing || localBriefing}
            </p>
            <p className="mt-2 text-[10px] text-[#78817B]">
              {briefing
                ? `Model: ${briefing.model_used} • ${new Date(briefing.generated_at).toLocaleString()}`
                : "Deterministic preview — generate for an LLM narrative."}
            </p>
            <div className="mt-3 border-t border-[#1F2421]/[0.07] pt-3">
              <p className="text-[10px] font-semibold uppercase tracking-[0.12em] text-[#78817B]">
                Next actions
              </p>
              <div className="mt-2 space-y-1.5">
                {insights.slice(0, 4).map((insight) => {
                  const tone = LEVEL_STYLE[insight.tone];
                  return (
                    <div
                      key={insight.text}
                      className="flex items-start gap-2 rounded-lg border border-[#1F2421]/[0.06] bg-white/55 px-2.5 py-2"
                    >
                      <span
                        className="mt-1 h-1.5 w-1.5 shrink-0 rounded-full"
                        style={{ background: tone.color }}
                      />
                      <p className="min-w-0 flex-1 text-[11px] leading-snug text-[#2C322E]">
                        {insight.text}
                      </p>
                      {insight.tab && (
                        <button
                          onClick={() => onNavigate(insight.tab!)}
                          className="shrink-0 text-[10px] font-medium text-[#4E6351] hover:underline"
                        >
                          {insight.action || "Open"}
                        </button>
                      )}
                    </div>
                  );
                })}
              </div>
            </div>
          </section>

          <section className="panel p-5">
            <div className="flex items-center justify-between gap-3">
              <div>
                <h3 className="flex items-center gap-2 text-sm font-semibold">
                  <Gauge className="h-4 w-4 text-[#6A7058]" /> Operational health
                </h3>
                <p className="mt-0.5 text-[11px] text-[#78817B]">
                  {readiness >= 75
                    ? "Stable — keep the review cadence."
                    : readiness >= 50
                      ? "Watch — clear aged reviews and fleet flags."
                      : "Pressured — prioritize critical items and offline devices."}
                </p>
              </div>
              <ScoreRing score={readiness} color={readinessColor} size={56} />
            </div>
            <div className="mt-4 border-t border-[#1F2421]/[0.07] pt-3">
              <div className="flex items-center justify-between">
                <p className="text-[10px] font-semibold uppercase tracking-[0.12em] text-[#78817B]">
                  Review SLA aging
                </p>
                <button
                  onClick={() => onNavigate("incidents")}
                  className="text-[10px] font-medium text-[#4E6351] hover:underline"
                >
                  Open queue
                </button>
              </div>
              <div className="mt-2 grid grid-cols-4 gap-2">
                {aging.map((bucket) => (
                  <div
                    key={bucket.label}
                    className="rounded-lg border border-[#1F2421]/[0.06] bg-white/55 px-2 py-1.5 text-center"
                  >
                    <p className="text-sm font-bold" style={{ color: bucket.color }}>
                      {bucket.count}
                    </p>
                    <p className="text-[9px] text-[#78817B]">{bucket.label}</p>
                  </div>
                ))}
              </div>
            </div>
            <p className="mt-3 rounded-lg border border-[#1F2421]/[0.06] bg-white/55 px-2.5 py-2 text-[10px] leading-relaxed text-[#5F6862]">
              <span className="font-medium text-[#1F2421]">AI layer:</span>{" "}
              {monitoring?.llm_config.groq_configured || monitoring?.llm_config.gemini_configured
                ? `${[
                    monitoring?.llm_config.groq_configured ? "Groq" : "",
                    monitoring?.llm_config.gemini_configured ? "Gemini" : "",
                  ]
                    .filter(Boolean)
                    .join(" + ")} configured`
                : "no live provider key — deterministic fallback"}{" "}
              • {aiTotal} request(s) • {aiFallbacks} fallback(s) • {criticalEvents24h} critical
              guard event(s) 24h
            </p>
          </section>
        </div>
      </div>

      <section className="panel p-5">
          <div className="flex flex-wrap items-center justify-between gap-3">
            <div>
              <h3 className="flex items-center gap-2 text-sm font-semibold">
                <ShieldAlert className="h-4 w-4 text-[#B8764C]" /> Fleet risk radar
              </h3>
              <p className="mt-0.5 text-[11px] text-[#78817B]">
                Armed-offline, degraded defence, stale location, battery, and command backlog.
              </p>
            </div>
            <button
              onClick={() => onNavigate("guard")}
              className="rounded-lg border border-[#1F2421]/[0.08] bg-white/55 px-3 py-1.5 text-[11px] font-medium text-[#5F6862] transition hover:border-[#5F7562]/30 hover:text-[#1F2421]"
            >
              Open fleet <ArrowRight className="ml-1 inline h-3 w-3" />
            </button>
          </div>

          <div className="mt-4 grid gap-2.5 md:grid-cols-2 xl:grid-cols-3">
            {fleetRisk.length === 0 ? (
              <div className="col-span-full rounded-xl border border-[#5F7562]/25 bg-[#5F7562]/[0.05] p-5 text-center text-xs text-[#4E6351]">
                <CheckCircle2 className="mx-auto mb-1.5 h-5 w-5" />
                No elevated fleet risk signals detected.
              </div>
            ) : (
              fleetRisk.slice(0, 6).map((item) => {
                const tone = LEVEL_STYLE[item.level];
                return (
                  <div
                    key={item.device.id}
                    className="rounded-xl border border-[#1F2421]/[0.08] bg-white/60 p-3.5"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="min-w-0">
                        <p className="truncate text-xs font-semibold text-[#1F2421]">
                          {item.device.label || item.device.model || "Android device"}
                        </p>
                        <p className="truncate text-[10px] text-[#78817B]">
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
                          className="rounded-md bg-white/60 px-1.5 py-0.5 text-[10px] text-[#5F6862]"
                        >
                          {flag}
                        </span>
                      ))}
                    </div>
                    <div className="mt-2 flex items-center justify-between text-[10px] text-[#78817B]">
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
    </div>
  );
}
