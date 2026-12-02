"use client";

import React, { useCallback, useEffect, useMemo, useState } from "react";
import {
  Activity,
  ArrowUpRight,
  Bot,
  CheckCircle2,
  Clock3,
  FileText,
  FileWarning,
  Gauge,
  Map as MapIcon,
  RefreshCw,
  Send,
  ShieldCheck,
  Smartphone,
  Sparkles,
  Zap,
} from "lucide-react";
import {
  Area,
  AreaChart,
  Bar,
  BarChart,
  CartesianGrid,
  Cell,
  LabelList,
  Pie,
  PieChart,
  PolarAngleAxis,
  RadialBar,
  RadialBarChart,
  ReferenceLine,
  ResponsiveContainer,
  Tooltip,
  XAxis,
  YAxis,
} from "recharts";
import {
  apiFetch,
  type AdminGuardDevice,
  type AdminGuardEvent,
  type AdminIncident,
  type AIBriefing,
  type AIMonitoring,
  type AuditLogEntry,
  type CaseFileListItem,
  type DashboardResponse,
  type GuardCommand,
} from "@/lib/api";
import type { TabId } from "@/lib/navigation";

const EMERALD = "#34D399";
const CYAN = "#22D3EE";
const BLUE = "#60A5FA";
const VIOLET = "#A78BFA";
const AMBER = "#FBBF24";
const ROSE = "#FB7185";
const ORANGE = "#FB923C";
const MUTED = "#94A3B8";
const GRID = "rgba(148,163,184,0.10)";

const PALETTE = [EMERALD, CYAN, BLUE, VIOLET, AMBER, ORANGE, ROSE];

const STATUS_COLORS: Record<string, string> = {
  active: EMERALD,
  submitted_for_review: AMBER,
  under_review: BLUE,
  additional_info_requested: ORANGE,
  approved: CYAN,
  closed: VIOLET,
  rejected: ROSE,
  pending: "#64748B",
};

const CASE_COLORS: Record<string, string> = {
  ai_enhanced: EMERALD,
  on_device_draft: AMBER,
  manual_draft: BLUE,
  pending: "#64748B",
};

const TOOLTIP_STYLE = {
  backgroundColor: "#0B1220",
  border: "1px solid rgba(148,163,184,0.18)",
  borderRadius: 12,
  boxShadow: "0 18px 40px -18px rgba(0,0,0,0.9)",
  fontSize: 12,
  padding: "10px 12px",
};

const TOOLTIP_LABEL_STYLE = { color: MUTED, fontSize: 11, marginBottom: 4 };
const TOOLTIP_ITEM_STYLE = { color: "#F8FAFC", fontSize: 12 };

type Tone = "emerald" | "cyan" | "blue" | "violet" | "amber" | "rose" | "gray";

const TONE_STYLES: Record<Tone, { color: string; background: string; border: string }> = {
  emerald: { color: EMERALD, background: "rgba(52,211,153,0.10)", border: "rgba(52,211,153,0.24)" },
  cyan: { color: CYAN, background: "rgba(34,211,238,0.10)", border: "rgba(34,211,238,0.24)" },
  blue: { color: BLUE, background: "rgba(96,165,250,0.10)", border: "rgba(96,165,250,0.24)" },
  violet: { color: VIOLET, background: "rgba(167,139,250,0.10)", border: "rgba(167,139,250,0.24)" },
  amber: { color: AMBER, background: "rgba(251,191,36,0.10)", border: "rgba(251,191,36,0.24)" },
  rose: { color: ROSE, background: "rgba(251,113,133,0.10)", border: "rgba(251,113,133,0.24)" },
  gray: { color: MUTED, background: "rgba(255,255,255,0.04)", border: "rgba(255,255,255,0.09)" },
};

type Props = {
  dashboard: DashboardResponse;
  incidents: AdminIncident[];
  guardDevices: AdminGuardDevice[];
  guardEvents: AdminGuardEvent[];
  monitoring: AIMonitoring | null;
  caseFiles: CaseFileListItem[];
  commands: GuardCommand[];
  auditLogs: AuditLogEntry[];
  activeEmergencies: number;
  token: string;
  onNavigate: (tab: TabId) => void;
  onOpenCaseFile: (incidentId: string) => void;
};

function pretty(value: string) {
  return value.replace(/_/g, " ").replace(/\b\w/g, (char) => char.toUpperCase());
}

function dayKey(date: Date) {
  const pad = (value: number) => String(value).padStart(2, "0");
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`;
}

function dayLabel(date: Date) {
  return date.toLocaleDateString(undefined, { month: "short", day: "numeric" });
}

function buildDailySeries(dates: string[], days: number) {
  const buckets = new Map<string, number>();
  for (const raw of dates) {
    const date = new Date(raw);
    if (Number.isNaN(date.getTime())) continue;
    const key = dayKey(date);
    buckets.set(key, (buckets.get(key) || 0) + 1);
  }
  const series: Array<{ key: string; label: string; value: number }> = [];
  for (let offset = days - 1; offset >= 0; offset -= 1) {
    const date = new Date();
    date.setDate(date.getDate() - offset);
    const key = dayKey(date);
    series.push({ key, label: dayLabel(date), value: buckets.get(key) || 0 });
  }
  return series;
}

function buildSeveritySeries(events: AdminGuardEvent[], days: number) {
  const buckets = new Map<string, { info: number; warning: number; critical: number }>();
  for (const event of events) {
    const date = new Date(event.occurred_at);
    if (Number.isNaN(date.getTime())) continue;
    const key = dayKey(date);
    const current = buckets.get(key) || { info: 0, warning: 0, critical: 0 };
    if (event.severity === "critical") current.critical += 1;
    else if (event.severity === "warning") current.warning += 1;
    else current.info += 1;
    buckets.set(key, current);
  }
  const series: Array<{ label: string; info: number; warning: number; critical: number }> = [];
  for (let offset = days - 1; offset >= 0; offset -= 1) {
    const date = new Date();
    date.setDate(date.getDate() - offset);
    const current = buckets.get(dayKey(date)) || { info: 0, warning: 0, critical: 0 };
    series.push({ label: dayLabel(date), ...current });
  }
  return series;
}

function relativeTime(iso: string, now: number) {
  const timestamp = new Date(iso).getTime();
  if (Number.isNaN(timestamp)) return "";
  const seconds = Math.max(0, Math.round((now - timestamp) / 1000));
  if (seconds < 60) return `${seconds}s ago`;
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.round(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  const days = Math.round(hours / 24);
  return `${days}d ago`;
}

function AnimatedNumber({
  value,
  suffix = "",
  className = "",
}: {
  value: number;
  suffix?: string;
  className?: string;
}) {
  const [display, setDisplay] = useState(0);

  useEffect(() => {
    const duration = 800;
    const start = performance.now();
    let frame = 0;
    const tick = (now: number) => {
      const progress = Math.min(1, (now - start) / duration);
      const eased = 1 - Math.pow(1 - progress, 3);
      setDisplay(value * eased);
      if (progress < 1) frame = requestAnimationFrame(tick);
    };
    frame = requestAnimationFrame(tick);
    return () => cancelAnimationFrame(frame);
  }, [value]);

  return (
    <span className={className}>
      {Math.round(display).toLocaleString()}
      {suffix}
    </span>
  );
}

function Sparkline({ values, color }: { values: number[]; color: string }) {
  if (values.length < 2) return <div className="h-8" />;
  const max = Math.max(...values, 1);
  const points = values
    .map((value, index) => {
      const x = (index / (values.length - 1)) * 100;
      const y = 29 - (value / max) * 23;
      return `${x.toFixed(2)},${y.toFixed(2)}`;
    })
    .join(" ");

  return (
    <svg viewBox="0 0 100 32" preserveAspectRatio="none" className="h-8 w-full">
      <polygon points={`0,32 ${points} 100,32`} fill={color} fillOpacity={0.08} />
      <polyline
        points={points}
        fill="none"
        stroke={color}
        strokeWidth={1.8}
        strokeLinecap="round"
        strokeLinejoin="round"
        vectorEffect="non-scaling-stroke"
      />
    </svg>
  );
}

function StatusPill({ tone, children }: { tone: Tone; children: React.ReactNode }) {
  const style = TONE_STYLES[tone];
  return (
    <span
      className="inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-[10px] font-medium tracking-wide"
      style={{ color: style.color, background: style.background, borderColor: style.border }}
    >
      <span className="h-1.5 w-1.5 rounded-full" style={{ background: style.color }} />
      {children}
    </span>
  );
}

function Panel({
  title,
  icon,
  action,
  className = "",
  delay = 0,
  children,
}: {
  title: string;
  icon: React.ReactNode;
  action?: React.ReactNode;
  className?: string;
  delay?: number;
  children: React.ReactNode;
}) {
  return (
    <section
      className={`panel animate-fade-up p-5 ${className}`}
      style={{ animationDelay: `${delay}ms` }}
    >
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <div className="icon-chip">{icon}</div>
          <h3 className="text-sm font-semibold tracking-tight text-[#F8FAFC]">{title}</h3>
        </div>
        {action}
      </div>
      {children}
    </section>
  );
}

function StatCard({
  label,
  value,
  icon,
  accent,
  sub,
  progress,
  spark,
  delay,
}: {
  label: string;
  value: number;
  icon: React.ReactNode;
  accent: string;
  sub: string;
  progress: number;
  spark?: number[];
  delay: number;
}) {
  return (
    <div
      className="stat-card animate-fade-up relative overflow-hidden p-5"
      style={{ animationDelay: `${delay}ms` }}
    >
      <div
        className="pointer-events-none absolute -right-8 -top-10 h-28 w-28 rounded-full blur-3xl"
        style={{ background: accent, opacity: 0.14 }}
      />
      <div className="relative flex items-start justify-between">
        <div
          className="flex h-10 w-10 items-center justify-center rounded-xl"
          style={{ color: accent, background: `${accent}14`, boxShadow: `inset 0 0 0 1px ${accent}22` }}
        >
          {icon}
        </div>
        <span className="badge">live</span>
      </div>
      <p className="relative mt-4 text-[10px] font-semibold uppercase tracking-[0.16em] text-[#94A3B8]">
        {label}
      </p>
      <div className="relative mt-1 flex items-end justify-between gap-2">
        <AnimatedNumber value={value} className="text-3xl font-semibold tracking-tight text-[#F8FAFC]" />
        <p className="pb-1 text-right text-[11px] leading-4 text-[#94A3B8]">{sub}</p>
      </div>
      {spark && (
        <div className="relative mt-2">
          <Sparkline values={spark} color={accent} />
        </div>
      )}
      <div className="relative mt-3 h-1.5 w-full overflow-hidden rounded-full bg-white/[0.06]">
        <div
          className="bar-grow h-full rounded-full"
          style={{
            width: `${Math.max(progress > 0 ? 4 : 0, Math.min(100, progress))}%`,
            background: `linear-gradient(90deg, ${accent}, ${accent}66)`,
            boxShadow: `0 0 12px ${accent}33`,
          }}
        />
      </div>
    </div>
  );
}

function EmptyChart({ label }: { label: string }) {
  return (
    <div className="flex h-[210px] flex-col items-center justify-center gap-3 text-center">
      <div className="flex h-14 w-14 items-center justify-center rounded-full border border-dashed border-white/10 bg-white/[0.02]">
        <Activity className="h-5 w-5 text-[#475569]" />
      </div>
      <p className="max-w-[190px] text-[11px] text-[#64748B]">{label}</p>
    </div>
  );
}

function Donut({
  data,
  centerValue,
  centerLabel,
  emptyLabel,
}: {
  data: Array<{ name: string; value: number; color: string }>;
  centerValue: number;
  centerLabel: string;
  emptyLabel: string;
}) {
  const total = data.reduce((sum, item) => sum + item.value, 0);
  const chartData =
    total === 0 ? [{ name: "No data", value: 1, color: "rgba(255,255,255,0.06)" }] : data;

  return (
    <div>
      <div className="relative">
        <ResponsiveContainer width="100%" height={210}>
          <PieChart>
            <Pie
              data={chartData}
              dataKey="value"
              nameKey="name"
              cx="50%"
              cy="50%"
              innerRadius={64}
              outerRadius={88}
              paddingAngle={total === 0 ? 0 : 3}
              cornerRadius={6}
              stroke="none"
              animationDuration={1000}
            >
              {chartData.map((item) => (
                <Cell key={item.name} fill={item.color} />
              ))}
            </Pie>
            <Tooltip
              contentStyle={TOOLTIP_STYLE}
              labelStyle={TOOLTIP_LABEL_STYLE}
              itemStyle={TOOLTIP_ITEM_STYLE}
            />
          </PieChart>
        </ResponsiveContainer>
        <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center">
          <AnimatedNumber
            value={centerValue}
            className="text-3xl font-semibold tracking-tight text-[#F8FAFC]"
          />
          <p className="mt-0.5 text-[9px] font-semibold uppercase tracking-[0.18em] text-[#64748B]">
            {centerLabel}
          </p>
        </div>
      </div>
      {total === 0 ? (
        <p className="mt-3 text-center text-[10px] text-[#475569]">{emptyLabel}</p>
      ) : (
        <div className="mt-3 grid grid-cols-2 gap-x-3 gap-y-2">
          {data.map((item) => (
            <div key={item.name} className="flex items-center justify-between gap-2 text-[11px]">
              <span className="flex min-w-0 items-center gap-1.5 text-[#94A3B8]">
                <span
                  className="h-1.5 w-1.5 shrink-0 rounded-full"
                  style={{ background: item.color }}
                />
                <span className="truncate">{pretty(item.name)}</span>
              </span>
              <span className="font-medium text-[#F8FAFC]">{item.value}</span>
            </div>
          ))}
        </div>
      )}
    </div>
  );
}

export default function OverviewDashboard({
  dashboard,
  incidents,
  guardDevices,
  guardEvents,
  monitoring,
  caseFiles,
  commands,
  auditLogs,
  activeEmergencies,
  token,
  onNavigate,
  onOpenCaseFile,
}: Props) {
  const [now, setNow] = useState<number | null>(null);
  const [range, setRange] = useState<7 | 14 | 30>(14);
  const [briefing, setBriefing] = useState<AIBriefing | null>(null);
  const [briefingLoading, setBriefingLoading] = useState(false);
  const [briefingError, setBriefingError] = useState("");

  const loadBriefing = useCallback(async () => {
    if (!token) return;
    setBriefingLoading(true);
    setBriefingError("");
    try {
      const data = await apiFetch<AIBriefing>("/admin/ai/briefing", {}, token);
      setBriefing(data);
    } catch (err) {
      setBriefingError(err instanceof Error ? err.message : "AI briefing unavailable");
    } finally {
      setBriefingLoading(false);
    }
  }, [token]);

  useEffect(() => {
    setNow(Date.now());
    const interval = window.setInterval(() => setNow(Date.now()), 30000);
    return () => window.clearInterval(interval);
  }, []);

  const daily = useMemo(
    () => buildDailySeries(incidents.map((incident) => incident.occurred_at), range),
    [incidents, range]
  );
  const severityDaily = useMemo(() => buildSeveritySeries(guardEvents, 7), [guardEvents]);

  const statusData = useMemo(
    () =>
      Object.entries(dashboard.status_breakdown)
        .map(([name, value], index) => ({
          name,
          value,
          color: STATUS_COLORS[name] || PALETTE[index % PALETTE.length],
        }))
        .sort((a, b) => b.value - a.value),
    [dashboard.status_breakdown]
  );

  const categoryData = useMemo(
    () =>
      Object.entries(dashboard.category_breakdown)
        .map(([name, value], index) => ({
          name,
          value,
          color: PALETTE[index % PALETTE.length],
        }))
        .sort((a, b) => b.value - a.value)
        .slice(0, 7),
    [dashboard.category_breakdown]
  );

  const fleetData = useMemo(() => {
    const lockdown = guardDevices.filter((device) => device.lockdown_active).length;
    const armed = guardDevices.filter(
      (device) => !device.lockdown_active && device.online && device.armed
    ).length;
    const online = guardDevices.filter(
      (device) => !device.lockdown_active && device.online && !device.armed
    ).length;
    const offline = guardDevices.filter((device) => !device.online).length;
    return [
      { name: "Lockdown", value: lockdown, color: ROSE },
      { name: "Armed", value: armed, color: EMERALD },
      { name: "Online", value: online, color: CYAN },
      { name: "Offline", value: offline, color: "#334155" },
    ].filter((item) => item.value > 0);
  }, [guardDevices]);

  const casePipeline = useMemo(() => {
    const counts = new Map<string, number>();
    for (const file of caseFiles) {
      counts.set(file.case_file_status, (counts.get(file.case_file_status) || 0) + 1);
    }
    return Array.from(counts.entries())
      .map(([name, value]) => ({
        name,
        value,
        color: CASE_COLORS[name] || PALETTE[value % PALETTE.length],
      }))
      .sort((a, b) => b.value - a.value);
  }, [caseFiles]);

  const commandData = useMemo(() => {
    const counts = new Map<string, number>();
    for (const command of commands) {
      counts.set(command.status, (counts.get(command.status) || 0) + 1);
    }
    return Array.from(counts.entries()).map(([name, value]) => ({
      name,
      value,
      color:
        name === "acknowledged"
          ? EMERALD
          : name === "pending" || name === "delivered"
            ? AMBER
            : name === "failed" || name === "expired"
              ? ROSE
              : name === "cancelled"
                ? "#64748B"
                : BLUE,
    }));
  }, [commands]);

  const totalIncidents = dashboard.metrics.total_incidents;
  const awaitingReview = dashboard.metrics.awaiting_review;
  const onlineDevices = guardDevices.filter((device) => device.online).length;
  const lockdowns = guardDevices.filter((device) => device.lockdown_active).length;
  const pendingCommands = commands.filter(
    (command) => command.status === "pending" || command.status === "delivered"
  ).length;
  const acknowledgedCommands = commands.filter(
    (command) => command.status === "acknowledged"
  ).length;
  const aiEnhancedFiles = caseFiles.filter(
    (file) => file.case_file_status === "ai_enhanced"
  ).length;
  const criticalEvents = guardEvents.filter((event) => event.severity === "critical").length;
  const totalCaseFiles = caseFiles.length;

  const totalAiRequests = monitoring?.ai_stats.total_requests ?? 0;
  const fallbackRequests = monitoring?.ai_stats.fallback_requests ?? 0;
  const fallbackRate = totalAiRequests
    ? Math.round((fallbackRequests / totalAiRequests) * 100)
    : 0;
  const avgLatency = monitoring?.ai_stats.avg_latency_ms ?? 0;
  const totalTokens = monitoring?.ai_stats.total_tokens ?? 0;
  const mlLoaded = monitoring?.ml_stats.models_loaded ?? false;
  const groqReady = monitoring?.llm_config.groq_configured ?? false;
  const geminiReady = monitoring?.llm_config.gemini_configured ?? false;

  const databaseOk = /connect|ok|healthy|online/i.test(dashboard.system_health.database);
  const onlineRatio = guardDevices.length ? onlineDevices / guardDevices.length : 1;
  const integrity = Math.round(
    (databaseOk ? 30 : 0) +
      (dashboard.system_health.ml_models_loaded ? 25 : 0) +
      onlineRatio * 25 +
      (groqReady || geminiReady ? 20 : 0)
  );

  const rangeTotal = daily.reduce((sum, point) => sum + point.value, 0);
  const averageIncidents = rangeTotal / Math.max(1, daily.length);

  const todayIncidents = useMemo(() => {
    const key = dayKey(new Date());
    return incidents.filter((incident) => dayKey(new Date(incident.occurred_at)) === key).length;
  }, [incidents]);

  const reviewStages = useMemo(() => {
    const breakdown = dashboard.status_breakdown;
    const stage = (keys: string[]) =>
      keys.reduce((sum, key) => sum + (breakdown[key] || 0), 0);
    return [
      { label: "New / active", value: stage(["active"]), color: EMERALD },
      { label: "Submitted", value: stage(["submitted_for_review"]), color: AMBER },
      {
        label: "In review",
        value: stage(["under_review", "additional_info_requested"]),
        color: BLUE,
      },
      { label: "Approved", value: stage(["approved"]), color: CYAN },
      { label: "Closed", value: stage(["closed"]), color: VIOLET },
    ];
  }, [dashboard.status_breakdown]);

  const recentIncidents = useMemo(
    () =>
      [...incidents]
        .sort((a, b) => new Date(b.occurred_at).getTime() - new Date(a.occurred_at).getTime())
        .slice(0, 5),
    [incidents]
  );

  const topDevices = useMemo(
    () =>
      [...guardDevices]
        .sort((a, b) => {
          if (a.lockdown_active !== b.lockdown_active) return a.lockdown_active ? -1 : 1;
          if (a.online !== b.online) return a.online ? -1 : 1;
          if (a.armed !== b.armed) return a.armed ? -1 : 1;
          return (a.seconds_since_seen ?? 1e9) - (b.seconds_since_seen ?? 1e9);
        })
        .slice(0, 4),
    [guardDevices]
  );

  const timeline = useMemo(() => {
    const items: Array<{
      id: string;
      title: string;
      detail: string;
      at: string;
      tone: Tone;
    }> = [];

    for (const event of dashboard.recent_activity) {
      items.push({
        id: `incident-${event.id}`,
        title: pretty(event.event_type),
        detail:
          event.note ||
          `${pretty(event.actor_role)} update on incident ${event.incident_id.slice(0, 8)}`,
        at: event.timestamp,
        tone: "emerald",
      });
    }
    for (const event of guardEvents.slice(0, 12)) {
      items.push({
        id: `guard-${event.id}`,
        title: pretty(event.event_type),
        detail: event.note,
        at: event.occurred_at,
        tone:
          event.severity === "critical" ? "rose" : event.severity === "warning" ? "amber" : "cyan",
      });
    }
    for (const log of auditLogs.slice(0, 10)) {
      items.push({
        id: `audit-${log.id}`,
        title: pretty(log.action),
        detail: `${pretty(log.actor_role)} • ${pretty(log.resource_type)}`,
        at: log.created_at,
        tone: "violet",
      });
    }

    return items
      .sort((a, b) => new Date(b.at).getTime() - new Date(a.at).getTime())
      .slice(0, 6);
  }, [auditLogs, dashboard.recent_activity, guardEvents]);

  return (
    <div className="space-y-5">
      <section className="panel ai-glow animate-fade-up relative overflow-hidden p-6 md:p-7">
        <div className="pointer-events-none absolute -right-20 -top-24 h-72 w-72 rounded-full bg-[#34D399]/15 blur-3xl" />
        <div className="pointer-events-none absolute -bottom-28 left-1/3 h-64 w-64 rounded-full bg-[#22D3EE]/10 blur-3xl" />
        <div className="relative flex flex-col gap-6 xl:flex-row xl:items-center xl:justify-between">
          <div className="max-w-2xl">
            <div className="flex flex-wrap items-center gap-2">
              <span className="inline-flex items-center gap-2 rounded-full border border-[#34D399]/25 bg-[#34D399]/10 px-3 py-1 text-[10px] font-semibold uppercase tracking-[0.18em] text-[#34D399]">
                <Sparkles className="h-3 w-3" />
                AI operations briefing
              </span>
              <StatusPill tone={activeEmergencies > 0 ? "rose" : "gray"}>
                {activeEmergencies > 0
                  ? `${activeEmergencies} active ${activeEmergencies === 1 ? "emergency" : "emergencies"}`
                  : "No active emergencies"}
              </StatusPill>
              {briefing && (
                <StatusPill tone={briefing.used_fallback ? "amber" : "emerald"}>
                  {briefing.used_fallback ? "Deterministic fallback" : `${briefing.provider_used} live`}
                </StatusPill>
              )}
            </div>

            <h2 className="mt-4 text-2xl font-semibold tracking-tight md:text-3xl">
              Command <span className="text-gradient">overview</span>
            </h2>

            {briefingLoading ? (
              <div className="mt-3 flex items-center gap-2 text-xs text-[#94A3B8]">
                <RefreshCw className="h-3.5 w-3.5 animate-spin text-[#34D399]" />
                Generating briefing from live data...
              </div>
            ) : briefingError ? (
              <p className="mt-3 max-w-xl text-xs text-[#FB7185]">{briefingError}</p>
            ) : (
              <>
                <p className="mt-3 max-w-2xl whitespace-pre-line text-xs leading-5 text-[#CBD5E1]">
                  {briefing?.briefing ||
                    "Generate a live AI briefing from incident, fleet and AI telemetry."}
                </p>
                {briefing?.generated_at && (
                  <p className="mt-1 text-[10px] text-[#64748B]">
                    Generated {new Date(briefing.generated_at).toLocaleString()}
                  </p>
                )}
              </>
            )}

            <div className="mt-4 flex flex-wrap gap-2">
              <button
                onClick={() => onNavigate("live")}
                className="btn-primary px-4 py-2.5 text-xs"
              >
                <MapIcon className="h-4 w-4" />
                Open live map
                <ArrowUpRight className="h-3.5 w-3.5" />
              </button>
              <button
                onClick={() => onNavigate("incidents")}
                className="btn-ghost px-4 py-2.5 text-xs"
              >
                <FileWarning className="h-4 w-4 text-[#FBBF24]" />
                Review queue
                <span className="rounded-full bg-[#FBBF24]/15 px-1.5 py-0.5 text-[10px] text-[#FBBF24]">
                  {awaitingReview}
                </span>
              </button>
              <button
                onClick={loadBriefing}
                disabled={briefingLoading}
                className="btn-ghost px-3 py-2.5 text-xs disabled:opacity-50"
              >
                <RefreshCw className={`h-3.5 w-3.5 ${briefingLoading ? "animate-spin" : ""}`} />
                {briefing ? "Refresh AI briefing" : "Generate AI briefing"}
              </button>
            </div>

            <div className="mt-4 flex flex-wrap gap-2">
              <StatusPill tone={databaseOk ? "emerald" : "rose"}>
                {databaseOk ? "Database connected" : "Database degraded"}
              </StatusPill>
              <StatusPill tone={groqReady || geminiReady ? "violet" : "amber"}>
                {groqReady || geminiReady ? "AI providers ready" : "Fallback mode"}
              </StatusPill>
              <StatusPill tone="cyan">{todayIncidents} incidents today</StatusPill>
            </div>
          </div>

          <div className="flex shrink-0 items-center gap-5">
            <div className="relative flex h-40 w-40 items-center justify-center">
              <div
                className="absolute inset-0 rounded-full transition-all duration-1000"
                style={{
                  background: `conic-gradient(${EMERALD} ${integrity * 3.6}deg, rgba(255,255,255,0.06) ${integrity * 3.6}deg)`,
                  filter: "drop-shadow(0 0 18px rgba(52,211,153,0.16))",
                }}
              />
              <div className="absolute inset-[9px] rounded-full bg-[#0B1220]" />
              <div className="relative text-center">
                <p className="text-4xl font-semibold tracking-tight text-[#F8FAFC]">
                  <AnimatedNumber value={integrity} />
                </p>
                <p className="mt-1 text-[9px] font-semibold uppercase tracking-[0.2em] text-[#64748B]">
                  Integrity
                </p>
                <p className="mt-1 text-[10px] text-[#34D399]">
                  {integrity >= 90 ? "Excellent" : integrity >= 70 ? "Stable" : "Attention"}
                </p>
              </div>
            </div>
            <div className="hidden space-y-3 sm:block">
              <div>
                <p className="text-[10px] uppercase tracking-[0.16em] text-[#64748B]">Fleet online</p>
                <p className="mt-0.5 text-lg font-semibold text-[#F8FAFC]">
                  {onlineDevices}
                  <span className="text-xs text-[#64748B]">/{guardDevices.length}</span>
                </p>
              </div>
              <div>
                <p className="text-[10px] uppercase tracking-[0.16em] text-[#64748B]">AI fallback</p>
                <p className="mt-0.5 text-lg font-semibold text-[#F8FAFC]">{fallbackRate}%</p>
              </div>
              <div>
                <p className="text-[10px] uppercase tracking-[0.16em] text-[#64748B]">Critical signals</p>
                <p className="mt-0.5 text-lg font-semibold text-[#FB7185]">{criticalEvents}</p>
              </div>
            </div>
          </div>
        </div>
      </section>

      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard
          label="Total incidents"
          value={totalIncidents}
          icon={<FileWarning className="h-5 w-5" />}
          accent={EMERALD}
          sub={`${dashboard.metrics.active_incidents} active`}
          progress={100}
          spark={daily.map((point) => point.value)}
          delay={40}
        />
        <StatCard
          label="Awaiting review"
          value={awaitingReview}
          icon={<Clock3 className="h-5 w-5" />}
          accent={AMBER}
          sub={`${Math.round((awaitingReview / Math.max(1, totalIncidents)) * 100)}% of total`}
          progress={(awaitingReview / Math.max(1, totalIncidents)) * 100}
          delay={90}
        />
        <StatCard
          label="Guard online"
          value={onlineDevices}
          icon={<Smartphone className="h-5 w-5" />}
          accent={CYAN}
          sub={`${guardDevices.length} registered`}
          progress={(onlineDevices / Math.max(1, guardDevices.length)) * 100}
          delay={140}
        />
        <StatCard
          label="AI requests"
          value={totalAiRequests}
          icon={<Bot className="h-5 w-5" />}
          accent={VIOLET}
          sub={`${fallbackRate}% fallback`}
          progress={Math.min(100, totalAiRequests ? 100 - fallbackRate : 0)}
          delay={190}
        />
      </div>

      <div className="grid gap-5 xl:grid-cols-3">
        <Panel
          title="Incident volume"
          icon={<Activity className="h-4 w-4" />}
          className="xl:col-span-2"
          delay={80}
          action={
            <div className="flex items-center gap-2">
              <span className="hidden rounded-full bg-[#34D399]/10 px-2.5 py-1 text-[10px] font-medium text-[#34D399] sm:inline-flex">
                {todayIncidents} today
              </span>
              <div className="flex rounded-lg border border-white/[0.08] bg-white/[0.03] p-0.5">
                {([7, 14, 30] as const).map((value) => (
                  <button
                    key={value}
                    onClick={() => setRange(value)}
                    className={`rounded-md px-2 py-1 text-[10px] font-medium transition ${
                      range === value
                        ? "bg-[#34D399] text-[#04110D]"
                        : "text-[#94A3B8] hover:text-[#F8FAFC]"
                    }`}
                  >
                    {value}D
                  </button>
                ))}
              </div>
            </div>
          }
        >
          <div className="h-[260px] w-full">
            <ResponsiveContainer width="100%" height="100%">
              <AreaChart data={daily} margin={{ top: 8, right: 8, left: -22, bottom: 0 }}>
                <defs>
                  <linearGradient id="incidentFill" x1="0" y1="0" x2="0" y2="1">
                    <stop offset="0%" stopColor={EMERALD} stopOpacity={0.42} />
                    <stop offset="100%" stopColor={EMERALD} stopOpacity={0} />
                  </linearGradient>
                </defs>
                <CartesianGrid stroke={GRID} strokeDasharray="4 6" vertical={false} />
                <XAxis
                  dataKey="label"
                  tick={{ fill: "#64748B", fontSize: 10 }}
                  axisLine={false}
                  tickLine={false}
                  interval="preserveStartEnd"
                />
                <YAxis
                  allowDecimals={false}
                  tick={{ fill: "#64748B", fontSize: 10 }}
                  axisLine={false}
                  tickLine={false}
                  width={34}
                />
                <Tooltip
                  contentStyle={TOOLTIP_STYLE}
                  labelStyle={TOOLTIP_LABEL_STYLE}
                  itemStyle={TOOLTIP_ITEM_STYLE}
                  cursor={{ stroke: EMERALD, strokeOpacity: 0.18 }}
                />
                <ReferenceLine
                  y={averageIncidents}
                  stroke={CYAN}
                  strokeDasharray="4 6"
                  strokeOpacity={0.45}
                />
                <Area
                  type="monotone"
                  dataKey="value"
                  name="Incidents"
                  stroke={EMERALD}
                  strokeWidth={2.4}
                  fill="url(#incidentFill)"
                  animationDuration={1100}
                  dot={false}
                  activeDot={{ r: 4, fill: EMERALD, stroke: "#070B14", strokeWidth: 2 }}
                />
              </AreaChart>
            </ResponsiveContainer>
          </div>
          <div className="mt-2 flex items-center justify-between text-[10px] text-[#64748B]">
            <span>avg {averageIncidents.toFixed(1)}/day</span>
            <span>
              {rangeTotal} incidents in {range} days
            </span>
          </div>
        </Panel>

        <Panel
          title="Review queue"
          icon={<Gauge className="h-4 w-4" />}
          delay={140}
          action={
            <span className="rounded-full bg-[#34D399]/10 px-2.5 py-1 text-[10px] font-medium text-[#34D399]">
              {totalIncidents} total
            </span>
          }
        >
          <Donut
            data={statusData}
            centerValue={totalIncidents}
            centerLabel="incidents"
            emptyLabel="No incidents recorded yet."
          />
        </Panel>
      </div>

      <div className="grid gap-5 md:grid-cols-2 xl:grid-cols-3">
        <Panel
          title="Fleet posture"
          icon={<ShieldCheck className="h-4 w-4" />}
          delay={180}
          action={
            <span className="rounded-full bg-[#22D3EE]/10 px-2.5 py-1 text-[10px] font-medium text-[#22D3EE]">
              {onlineDevices}/{guardDevices.length} online
            </span>
          }
        >
          <Donut
            data={fleetData}
            centerValue={onlineDevices}
            centerLabel="online"
            emptyLabel="No Guard devices have synced yet."
          />
        </Panel>

        <Panel title="Category mix" icon={<FileWarning className="h-4 w-4" />} delay={220}>
          {categoryData.length === 0 ? (
            <EmptyChart label="No incident categories yet." />
          ) : (
            <div className="h-[250px] w-full">
              <ResponsiveContainer width="100%" height="100%">
                <BarChart
                  data={categoryData}
                  layout="vertical"
                  margin={{ top: 4, right: 28, left: 4, bottom: 4 }}
                >
                  <CartesianGrid stroke={GRID} strokeDasharray="4 6" horizontal={false} />
                  <XAxis type="number" hide allowDecimals={false} />
                  <YAxis
                    type="category"
                    dataKey="name"
                    width={104}
                    tick={{ fill: "#94A3B8", fontSize: 10 }}
                    axisLine={false}
                    tickLine={false}
                    tickFormatter={(value: string) => pretty(value)}
                  />
                  <Tooltip
                    contentStyle={TOOLTIP_STYLE}
                    labelStyle={TOOLTIP_LABEL_STYLE}
                    itemStyle={TOOLTIP_ITEM_STYLE}
                    cursor={{ fill: "rgba(255,255,255,0.03)" }}
                  />
                  <Bar
                    dataKey="value"
                    name="Incidents"
                    fill={EMERALD}
                    radius={[0, 7, 7, 0]}
                    barSize={13}
                    background={{ fill: "rgba(255,255,255,0.035)" }}
                    animationDuration={950}
                  >
                    {categoryData.map((item) => (
                      <Cell key={item.name} fill={item.color} />
                    ))}
                    <LabelList dataKey="value" position="right" fill="#94A3B8" fontSize={10} />
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>
          )}
        </Panel>

        <Panel
          title="AI health"
          icon={<Bot className="h-4 w-4" />}
          delay={260}
          action={
            <StatusPill tone={groqReady || geminiReady ? "violet" : "amber"}>
              {groqReady || geminiReady ? "Configured" : "Fallback"}
            </StatusPill>
          }
        >
          <div className="flex items-center gap-4">
            <div className="relative h-32 w-32 shrink-0">
              <ResponsiveContainer width="100%" height="100%">
                <RadialBarChart
                  innerRadius="74%"
                  outerRadius="100%"
                  data={[{ name: "Fallback", value: fallbackRate, fill: EMERALD }]}
                  startAngle={90}
                  endAngle={-270}
                >
                  <PolarAngleAxis type="number" domain={[0, 100]} tick={false} />
                  <RadialBar
                    background={{ fill: "rgba(255,255,255,0.05)" }}
                    dataKey="value"
                    cornerRadius={20}
                    animationDuration={1200}
                  />
                </RadialBarChart>
              </ResponsiveContainer>
              <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center">
                <AnimatedNumber
                  value={fallbackRate}
                  suffix="%"
                  className="text-xl font-semibold text-[#F8FAFC]"
                />
                <p className="text-[8px] font-semibold uppercase tracking-[0.16em] text-[#64748B]">
                  fallback
                </p>
              </div>
            </div>
            <div className="min-w-0 flex-1 space-y-2">
              {[
                { label: "Requests", value: totalAiRequests.toLocaleString() },
                { label: "Latency", value: `${Math.round(avgLatency)} ms` },
                { label: "Tokens", value: totalTokens.toLocaleString() },
                { label: "ML models", value: mlLoaded ? "Loaded" : "Offline" },
              ].map((row) => (
                <div
                  key={row.label}
                  className="flex items-center justify-between rounded-lg bg-white/[0.03] px-2.5 py-1.5 text-[11px]"
                >
                  <span className="text-[#94A3B8]">{row.label}</span>
                  <span className="font-medium text-[#F8FAFC]">{row.value}</span>
                </div>
              ))}
            </div>
          </div>
          <div className="mt-4 flex flex-wrap gap-2">
            <StatusPill tone={groqReady ? "emerald" : "gray"}>
              Groq {groqReady ? "ready" : "off"}
            </StatusPill>
            <StatusPill tone={geminiReady ? "cyan" : "gray"}>
              Gemini {geminiReady ? "ready" : "off"}
            </StatusPill>
            <StatusPill tone={mlLoaded ? "blue" : "gray"}>
              ML {mlLoaded ? "loaded" : "off"}
            </StatusPill>
          </div>
        </Panel>
      </div>

      <div className="grid gap-5 xl:grid-cols-3">
        <Panel
          title="Guard event pulse"
          icon={<Zap className="h-4 w-4" />}
          className="xl:col-span-2"
          delay={300}
          action={
            <div className="flex flex-wrap gap-2">
              <StatusPill tone="cyan">Info</StatusPill>
              <StatusPill tone="amber">Warning</StatusPill>
              <StatusPill tone="rose">Critical</StatusPill>
            </div>
          }
        >
          <div className="h-[230px] w-full">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={severityDaily} margin={{ top: 8, right: 8, left: -22, bottom: 0 }}>
                <CartesianGrid stroke={GRID} strokeDasharray="4 6" vertical={false} />
                <XAxis
                  dataKey="label"
                  tick={{ fill: "#64748B", fontSize: 10 }}
                  axisLine={false}
                  tickLine={false}
                  interval="preserveStartEnd"
                />
                <YAxis
                  allowDecimals={false}
                  tick={{ fill: "#64748B", fontSize: 10 }}
                  axisLine={false}
                  tickLine={false}
                  width={34}
                />
                <Tooltip
                  contentStyle={TOOLTIP_STYLE}
                  labelStyle={TOOLTIP_LABEL_STYLE}
                  itemStyle={TOOLTIP_ITEM_STYLE}
                  cursor={{ fill: "rgba(255,255,255,0.03)" }}
                />
                <Bar dataKey="info" name="Info" stackId="severity" fill={CYAN} barSize={18} />
                <Bar dataKey="warning" name="Warning" stackId="severity" fill={AMBER} barSize={18} />
                <Bar
                  dataKey="critical"
                  name="Critical"
                  stackId="severity"
                  fill={ROSE}
                  radius={[5, 5, 0, 0]}
                  barSize={18}
                  animationDuration={950}
                />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Panel>

        <Panel
          title="Review funnel"
          icon={<CheckCircle2 className="h-4 w-4" />}
          delay={340}
          action={
            <span className="rounded-full bg-[#FBBF24]/10 px-2.5 py-1 text-[10px] font-medium text-[#FBBF24]">
              {awaitingReview} waiting
            </span>
          }
        >
          <div className="space-y-3">
            {reviewStages.map((stage) => (
              <div key={stage.label}>
                <div className="mb-1 flex items-center justify-between text-[11px]">
                  <span className="text-[#94A3B8]">{stage.label}</span>
                  <span className="font-medium text-[#F8FAFC]">{stage.value}</span>
                </div>
                <div className="h-1.5 overflow-hidden rounded-full bg-white/[0.06]">
                  <div
                    className="bar-grow h-full rounded-full"
                    style={{
                      width: `${Math.max(
                        stage.value > 0 ? 4 : 0,
                        Math.min(100, (stage.value / Math.max(1, totalIncidents)) * 100)
                      )}%`,
                      background: `linear-gradient(90deg, ${stage.color}, ${stage.color}66)`,
                    }}
                  />
                </div>
              </div>
            ))}
          </div>
          <button
            onClick={() => onNavigate("incidents")}
            className="btn-ghost mt-4 w-full py-2 text-[11px] text-[#34D399]"
          >
            Open review queue <ArrowUpRight className="h-3 w-3" />
          </button>
        </Panel>
      </div>

      <div className="grid gap-5 xl:grid-cols-3">
        <Panel
          title="Case-file pipeline"
          icon={<FileText className="h-4 w-4" />}
          className="xl:col-span-2"
          delay={360}
          action={
            <span className="rounded-full bg-[#A78BFA]/10 px-2.5 py-1 text-[10px] font-medium text-[#A78BFA]">
              {Math.round((aiEnhancedFiles / Math.max(1, totalCaseFiles)) * 100)}% AI
            </span>
          }
        >
          {totalCaseFiles === 0 ? (
            <EmptyChart label="No case files have synced yet." />
          ) : (
            <div className="space-y-4">
              <div className="flex items-end justify-between">
                <p className="text-3xl font-semibold tracking-tight text-[#F8FAFC]">
                  <AnimatedNumber value={totalCaseFiles} />
                  <span className="ml-1 text-xs font-normal text-[#64748B]">drafts</span>
                </p>
                <button
                  onClick={() => onNavigate("casefiles")}
                  className="flex items-center gap-1 text-[11px] font-medium text-[#34D399] hover:underline"
                >
                  Open queue <ArrowUpRight className="h-3 w-3" />
                </button>
              </div>
              <div className="flex h-2.5 overflow-hidden rounded-full bg-white/[0.05]">
                {casePipeline.map((item) => (
                  <div
                    key={item.name}
                    className="bar-grow h-full first:rounded-l-full last:rounded-r-full"
                    style={{
                      width: `${(item.value / totalCaseFiles) * 100}%`,
                      background: item.color,
                    }}
                    title={`${pretty(item.name)}: ${item.value}`}
                  />
                ))}
              </div>
              <div className="grid gap-2 sm:grid-cols-2">
                {casePipeline.map((item) => (
                  <div
                    key={item.name}
                    className="flex items-center justify-between rounded-lg bg-white/[0.03] px-3 py-2 text-[11px]"
                  >
                    <span className="flex items-center gap-2 text-[#94A3B8]">
                      <span className="h-1.5 w-1.5 rounded-full" style={{ background: item.color }} />
                      {pretty(item.name)}
                    </span>
                    <span className="font-medium text-[#F8FAFC]">{item.value}</span>
                  </div>
                ))}
              </div>
              {caseFiles[0] && (
                <button
                  onClick={() => onOpenCaseFile(caseFiles[0].incident_id)}
                  className="flex w-full items-center justify-between rounded-xl border border-white/[0.07] bg-white/[0.02] px-3 py-2.5 text-left transition hover:border-[#34D399]/30 hover:bg-[#34D399]/[0.04]"
                >
                  <span className="min-w-0">
                    <span className="block truncate text-[11px] font-medium text-[#F8FAFC]">
                      {caseFiles[0].incident_title}
                    </span>
                    <span className="text-[10px] text-[#64748B]">
                      Latest draft • v{caseFiles[0].version}
                    </span>
                  </span>
                  <ArrowUpRight className="h-3.5 w-3.5 shrink-0 text-[#34D399]" />
                </button>
              )}
            </div>
          )}
        </Panel>

        <Panel title="Command outcomes" icon={<Send className="h-4 w-4" />} delay={400}>
          <Donut
            data={commandData}
            centerValue={commands.length}
            centerLabel="commands"
            emptyLabel="No Guard commands have been queued yet."
          />
          <div className="mt-3 grid grid-cols-2 gap-2 text-[11px]">
            <div className="rounded-lg bg-white/[0.03] px-3 py-2">
              <p className="text-[#64748B]">Pending</p>
              <p className="mt-0.5 font-semibold text-[#FBBF24]">{pendingCommands}</p>
            </div>
            <div className="rounded-lg bg-white/[0.03] px-3 py-2">
              <p className="text-[#64748B]">Acknowledged</p>
              <p className="mt-0.5 font-semibold text-[#34D399]">{acknowledgedCommands}</p>
            </div>
          </div>
        </Panel>
      </div>

      <div className="grid gap-5 xl:grid-cols-3">
        <Panel
          title="Guard fleet"
          icon={<Smartphone className="h-4 w-4" />}
          className="xl:col-span-2"
          delay={420}
          action={
            <button
              onClick={() => onNavigate("guard")}
              className="text-[10px] font-medium text-[#34D399] hover:underline"
            >
              View all devices
            </button>
          }
        >
          {topDevices.length === 0 ? (
            <EmptyChart label="No Guard devices have synced yet." />
          ) : (
            <div className="grid gap-2.5 sm:grid-cols-2">
              {topDevices.map((device) => {
                const battery = Math.max(0, Math.min(100, device.battery_percent ?? 0));
                const batteryColor = battery <= 20 ? ROSE : battery <= 45 ? AMBER : EMERALD;
                return (
                  <div
                    key={device.id}
                    className="rounded-xl border border-white/[0.06] bg-white/[0.02] p-3 transition hover:border-[#34D399]/25"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="flex min-w-0 items-center gap-2.5">
                        <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-white/[0.04] text-[#94A3B8]">
                          <Smartphone className="h-4 w-4" />
                        </div>
                        <div className="min-w-0">
                          <p className="truncate text-xs font-medium text-[#F8FAFC]">
                            {device.label}
                          </p>
                          <p className="truncate text-[10px] text-[#64748B]">
                            {device.user_name || device.user_email || "Unassigned"}
                          </p>
                        </div>
                      </div>
                      <span
                        className={`shrink-0 rounded-full px-2 py-0.5 text-[9px] font-semibold ${
                          device.lockdown_active
                            ? "bg-[#FB7185]/15 text-[#FDA4AF]"
                            : device.online
                              ? "bg-[#34D399]/10 text-[#34D399]"
                              : "bg-white/[0.04] text-[#64748B]"
                        }`}
                      >
                        {device.lockdown_active ? "Lockdown" : device.online ? "Online" : "Offline"}
                      </span>
                    </div>
                    <div className="mt-3 flex items-center gap-2">
                      <span className="w-8 text-[10px] text-[#64748B]">{battery}%</span>
                      <div className="h-1 flex-1 overflow-hidden rounded-full bg-white/[0.06]">
                        <div
                          className="bar-grow h-full rounded-full"
                          style={{ width: `${battery}%`, background: batteryColor }}
                        />
                      </div>
                      <span className="text-[10px] text-[#64748B]">
                        {device.armed ? "Armed" : "Disarmed"}
                      </span>
                    </div>
                    <div className="mt-2 flex items-center justify-between text-[9px] text-[#475569]">
                      <span>{device.network_type || "network n/a"}</span>
                      <span>
                        {device.last_seen_at && now
                          ? `seen ${relativeTime(device.last_seen_at, now)}`
                          : "not seen"}
                      </span>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </Panel>

        <Panel title="Recent incidents" icon={<FileWarning className="h-4 w-4" />} delay={460}>
          {recentIncidents.length === 0 ? (
            <EmptyChart label="No incidents have been reported yet." />
          ) : (
            <div className="divide-y divide-white/[0.05]">
              {recentIncidents.map((incident) => (
                <button
                  key={incident.id}
                  onClick={() => onNavigate("incidents")}
                  className="flex w-full items-center gap-2.5 py-2.5 text-left transition hover:bg-white/[0.02]"
                >
                  <span
                    className="h-1.5 w-1.5 shrink-0 rounded-full"
                    style={{ background: STATUS_COLORS[incident.status] || MUTED }}
                  />
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-xs font-medium text-[#F8FAFC]">
                      {incident.title}
                    </p>
                    <p className="mt-0.5 truncate text-[10px] text-[#64748B]">
                      {pretty(incident.category)} • {incident.device_brand || "Device n/a"}
                    </p>
                  </div>
                  <span className="shrink-0 text-[9px] text-[#64748B]">
                    {now ? relativeTime(incident.occurred_at, now) : ""}
                  </span>
                </button>
              ))}
            </div>
          )}
          <button
            onClick={() => onNavigate("incidents")}
            className="btn-ghost mt-3 w-full py-2 text-[11px] text-[#34D399]"
          >
            Open queue <ArrowUpRight className="h-3 w-3" />
          </button>
        </Panel>
      </div>

      <div className="grid gap-5 xl:grid-cols-3">
        <Panel
          title="Live activity"
          icon={<Activity className="h-4 w-4" />}
          className="xl:col-span-2"
          delay={480}
          action={
            <span className="flex items-center gap-1.5 rounded-full bg-[#34D399]/10 px-2.5 py-1 text-[10px] font-medium text-[#34D399]">
              <span className="h-1.5 w-1.5 animate-pulse rounded-full bg-[#34D399]" />
              streaming
            </span>
          }
        >
          {timeline.length === 0 ? (
            <EmptyChart label="Activity appears here after the first device sync." />
          ) : (
            <div className="relative">
              {timeline.map((item, index) => {
                const tone = TONE_STYLES[item.tone];
                return (
                  <div
                    key={item.id}
                    className="group relative flex gap-3 rounded-xl px-2 py-2.5 transition hover:bg-white/[0.025]"
                  >
                    <div className="relative mt-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-full">
                      <span
                        className="absolute inset-0 rounded-full"
                        style={{ background: tone.background, border: `1px solid ${tone.border}` }}
                      />
                      <span
                        className="relative h-1.5 w-1.5 rounded-full"
                        style={{ background: tone.color }}
                      />
                    </div>
                    {index < timeline.length - 1 && (
                      <span className="absolute left-[21px] top-9 h-[calc(100%-1.5rem)] w-px bg-white/[0.06]" />
                    )}
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <p className="truncate text-xs font-medium text-[#F8FAFC]">{item.title}</p>
                        <span className="shrink-0 text-[10px] text-[#64748B]">
                          {now ? relativeTime(item.at, now) : ""}
                        </span>
                      </div>
                      <p className="mt-0.5 line-clamp-1 text-[11px] text-[#94A3B8]">
                        {item.detail}
                      </p>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </Panel>

        <Panel title="System health" icon={<ShieldCheck className="h-4 w-4" />} delay={520}>
          <div className="space-y-2">
            {[
              {
                label: "Database",
                value: databaseOk ? "Connected" : dashboard.system_health.database,
                ok: databaseOk,
              },
              {
                label: "ML models",
                value: dashboard.system_health.ml_models_loaded ? "Loaded" : "Offline",
                ok: dashboard.system_health.ml_models_loaded,
              },
              {
                label: "AI providers",
                value: groqReady || geminiReady ? "Ready" : "Fallback",
                ok: groqReady || geminiReady,
              },
              {
                label: "Outbox sync",
                value: `${dashboard.metrics.total_synced_outbox_events.toLocaleString()} events`,
                ok: true,
              },
            ].map((row) => (
              <div
                key={row.label}
                className="flex items-center justify-between rounded-lg bg-white/[0.03] px-3 py-2 text-[11px]"
              >
                <span className="flex items-center gap-2 text-[#94A3B8]">
                  <span
                    className={`h-1.5 w-1.5 rounded-full ${row.ok ? "bg-[#34D399]" : "bg-[#FB7185]"}`}
                  />
                  {row.label}
                </span>
                <span className="font-medium text-[#F8FAFC]">{row.value}</span>
              </div>
            ))}
          </div>
          <div className="mt-3 flex items-center justify-between rounded-lg border border-white/[0.06] px-3 py-2 text-[10px] text-[#64748B]">
            <span>ML version</span>
            <span className="font-mono text-[#94A3B8]">
              {dashboard.system_health.ml_model_version}
            </span>
          </div>
        </Panel>
      </div>
    </div>
  );
}
