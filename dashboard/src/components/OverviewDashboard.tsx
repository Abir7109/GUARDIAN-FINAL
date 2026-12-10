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

const EMERALD = "#5F7562";
const CYAN = "#7A8569";
const BLUE = "#687A7B";
const VIOLET = "#7A7782";
const AMBER = "#B58A42";
const ROSE = "#B55858";
const ORANGE = "#B8764C";
const MUTED = "#6E7871";
const GRID = "rgba(110,120,113,0.12)";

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
  backgroundColor: "rgba(252, 252, 250, 0.97)",
  border: "1px solid rgba(31, 36, 33, 0.14)",
  borderRadius: 12,
  boxShadow: "0 18px 40px -18px rgba(20, 26, 18, 0.45)",
  fontSize: 12,
  padding: "10px 12px",
  color: "#1F2421",
};

const TOOLTIP_LABEL_STYLE = { color: "#5B645D", fontSize: 11, marginBottom: 4 };
const TOOLTIP_ITEM_STYLE = { color: "#1F2421", fontSize: 12 };

type Tone = "emerald" | "cyan" | "blue" | "violet" | "amber" | "rose" | "gray";

const UNIFIED_ICON_TONE = {
  color: "#4E6351",
  background: "rgba(95, 117, 98, 0.10)",
  border: "rgba(95, 117, 98, 0.22)",
};

const TONE_STYLES: Record<Tone, { color: string; background: string; border: string }> = {
  emerald: UNIFIED_ICON_TONE,
  cyan: UNIFIED_ICON_TONE,
  blue: UNIFIED_ICON_TONE,
  violet: UNIFIED_ICON_TONE,
  amber: UNIFIED_ICON_TONE,
  rose: UNIFIED_ICON_TONE,
  gray: UNIFIED_ICON_TONE,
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
      className={`panel animate-fade-up flex h-full flex-col border-[#1F2421]/12 bg-white/80 p-5 ${className}`}
      style={{ animationDelay: `${delay}ms` }}
    >
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <div className="flex h-8 w-8 items-center justify-center rounded-xl border border-[#5F7562]/20 bg-[#5F7562]/12 text-[#3F5342]">
            {icon}
          </div>
          <h3 className="text-sm font-semibold tracking-tight text-[#141815]">{title}</h3>
        </div>
        {action}
      </div>
      <div className="flex flex-1 flex-col justify-between">{children}</div>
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
      className="panel animate-fade-up relative flex h-full flex-col justify-between overflow-hidden border-[#1F2421]/12 bg-white/80 p-5"
      style={{ animationDelay: `${delay}ms` }}
    >
      <div className="relative flex items-start justify-between">
        <div className="flex h-10 w-10 items-center justify-center rounded-xl border border-[#5F7562]/20 bg-[#5F7562]/12 text-[#3F5342]">
          {icon}
        </div>
        <span className="rounded-full border border-[#5F7562]/25 bg-[#5F7562]/12 px-2 py-0.5 text-[10px] font-semibold uppercase tracking-wider text-[#3F5342]">
          live
        </span>
      </div>
      <p className="relative mt-4 text-[10px] font-semibold uppercase tracking-[0.16em] text-[#434C46]">
        {label}
      </p>
      <div className="relative mt-1 flex items-end justify-between gap-2">
        <AnimatedNumber value={value} className="text-3xl font-semibold tracking-tight text-[#141815]" />
        <p className="pb-1 text-right text-[11px] font-medium leading-4 text-[#434C46]">{sub}</p>
      </div>
      {spark && (
        <div className="relative mt-2">
          <Sparkline values={spark} color={accent} />
        </div>
      )}
      <div className="relative mt-3 h-1.5 w-full overflow-hidden rounded-full bg-[#1F2421]/10">
        <div
          className="bar-grow h-full rounded-full"
          style={{
            width: `${Math.max(progress > 0 ? 4 : 0, Math.min(100, progress))}%`,
            background: `linear-gradient(90deg, ${accent}, ${accent}88)`,
          }}
        />
      </div>
    </div>
  );
}

function EmptyChart({ label }: { label: string }) {
  return (
    <div className="flex h-[210px] flex-col items-center justify-center gap-3 text-center">
      <div className="flex h-14 w-14 items-center justify-center rounded-full border border-dashed border-[#1F2421]/20 bg-white/70">
        <Activity className="h-5 w-5 text-[#3F5342]" />
      </div>
      <p className="max-w-[200px] text-[11px] font-medium text-[#434C46]">{label}</p>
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
    total === 0 ? [{ name: "No data", value: 1, color: "rgba(31,36,33,0.10)" }] : data;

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
              isAnimationActive={false}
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
            className="text-3xl font-semibold tracking-tight text-[#141815]"
          />
          <p className="mt-0.5 text-[9px] font-semibold uppercase tracking-[0.18em] text-[#434C46]">
            {centerLabel}
          </p>
        </div>
      </div>
      {total === 0 ? (
        <p className="mt-3 text-center text-[11px] font-medium text-[#434C46]">{emptyLabel}</p>
      ) : (
        <div className="mt-3 grid grid-cols-2 gap-x-3 gap-y-2">
          {data.map((item) => (
            <div key={item.name} className="flex items-center justify-between gap-2 text-[11px]">
              <span className="flex min-w-0 items-center gap-1.5 text-[#434C46]">
                <span
                  className="h-1.5 w-1.5 shrink-0 rounded-full"
                  style={{ background: item.color }}
                />
                <span className="truncate">{pretty(item.name)}</span>
              </span>
              <span className="font-semibold text-[#141815]">{item.value}</span>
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

  const [inspectorTab, setInspectorTab] = useState<"statistics" | "activity">("statistics");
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


  const aiLiveRatio = totalAiRequests
    ? Math.max(0, Math.round(((totalAiRequests - fallbackRequests) / totalAiRequests) * 100))
    : groqReady || geminiReady
      ? 100
      : 0;

  return (
    <div className="grid items-start gap-5 xl:grid-cols-[minmax(0,1fr)_330px]">
      <div className="min-w-0 space-y-5">
        <section className="panel ai-glow animate-fade-up relative overflow-hidden p-6 md:p-7">
        <div className="pointer-events-none absolute -right-20 -top-24 h-72 w-72 rounded-full bg-[#5F7562]/15 blur-3xl" />
        <div className="pointer-events-none absolute -bottom-28 left-1/3 h-64 w-64 rounded-full bg-[#7A8569]/10 blur-3xl" />
        <div className="relative flex flex-col gap-6 xl:flex-row xl:items-center xl:justify-between">
          <div className="max-w-2xl">
            <div className="flex flex-wrap items-center gap-2">
              <span className="inline-flex items-center gap-2 rounded-full border border-[#5F7562]/25 bg-[#5F7562]/12 px-3 py-1 text-[10px] font-semibold uppercase tracking-[0.18em] text-[#4E6351]">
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
              <div className="mt-3 flex items-center gap-2 text-xs text-[#5F6862]">
                <RefreshCw className="h-3.5 w-3.5 animate-spin text-[#4E6351]" />
                Generating briefing from live data...
              </div>
            ) : briefingError ? (
              <p className="mt-3 max-w-xl text-xs text-[#9E3B3B]">{briefingError}</p>
            ) : (
              <>
                <p className="mt-3 max-w-2xl whitespace-pre-line text-xs leading-5 text-[#2C322E]">
                  {briefing?.briefing ||
                    "Generate a live AI briefing from incident, fleet and AI telemetry."}
                </p>
                {briefing?.generated_at && (
                  <p className="mt-1 text-[10px] text-[#78817B]">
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
                <FileWarning className="h-4 w-4 text-[#3F5342]" />
                Review queue
                <span className="rounded-full bg-[#B58A42]/15 px-1.5 py-0.5 text-[10px] text-[#8C6226]">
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
                  background: `conic-gradient(${EMERALD} ${integrity * 3.6}deg, rgba(31,36,33,0.07) ${integrity * 3.6}deg)`,
                  filter: "drop-shadow(0 0 18px rgba(52,211,153,0.16))",
                }}
              />
              <div className="absolute inset-[9px] rounded-full bg-white/65" />
              <div className="relative text-center">
                <p className="text-4xl font-semibold tracking-tight text-[#1F2421]">
                  <AnimatedNumber value={integrity} />
                </p>
                <p className="mt-1 text-[9px] font-semibold uppercase tracking-[0.2em] text-[#78817B]">
                  Integrity
                </p>
                <p className="mt-1 text-[10px] text-[#4E6351]">
                  {integrity >= 90 ? "Excellent" : integrity >= 70 ? "Stable" : "Attention"}
                </p>
              </div>
            </div>
            <div className="hidden space-y-3 sm:block">
              <div>
                <p className="text-[10px] uppercase tracking-[0.16em] text-[#78817B]">Fleet online</p>
                <p className="mt-0.5 text-lg font-semibold text-[#1F2421]">
                  {onlineDevices}
                  <span className="text-xs text-[#78817B]">/{guardDevices.length}</span>
                </p>
              </div>
              <div>
                <p className="text-[10px] uppercase tracking-[0.16em] text-[#78817B]">AI fallback</p>
                <p className="mt-0.5 text-lg font-semibold text-[#1F2421]">{fallbackRate}%</p>
              </div>
              <div>
                <p className="text-[10px] uppercase tracking-[0.16em] text-[#78817B]">Critical signals</p>
                <p className="mt-0.5 text-lg font-semibold text-[#9E3B3B]">{criticalEvents}</p>
              </div>
            </div>
          </div>
        </div>
      </section>

        {/* Bottom Smoked-Glass Horizontal Dock */}
        <div className="grid gap-3 md:grid-cols-3">
          <div className="smoked-glass rounded-[24px] p-4 text-white">
            <div className="mb-2 flex items-center justify-between">
              <p className="text-xs font-semibold tracking-tight text-white">Incidents</p>
              <span className="text-[10px] text-white/65">live</span>
            </div>
            <div className="grid grid-cols-3 gap-2 text-[11px]">
              <div>
                <p className="text-[10px] text-white/60">Total</p>
                <p className="mt-0.5 text-sm font-semibold text-white">{totalIncidents}</p>
              </div>
              <div>
                <p className="text-[10px] text-white/60">Active</p>
                <p className="mt-0.5 text-sm font-semibold text-white">{dashboard.metrics.active_incidents}</p>
              </div>
              <div>
                <p className="text-[10px] text-white/60">Review</p>
                <p className="mt-0.5 text-sm font-semibold text-white">{awaitingReview}</p>
              </div>
            </div>
          </div>

          <div className="smoked-glass rounded-[24px] p-4 text-white">
            <div className="mb-2 flex items-center justify-between">
              <p className="text-xs font-semibold tracking-tight text-white">Guard Fleet</p>
              <span className="text-[10px] text-white/65">devices</span>
            </div>
            <div className="grid grid-cols-3 gap-2 text-[11px]">
              <div>
                <p className="text-[10px] text-white/60">Online</p>
                <p className="mt-0.5 text-sm font-semibold text-white">{onlineDevices}/{guardDevices.length}</p>
              </div>
              <div>
                <p className="text-[10px] text-white/60">Lockdown</p>
                <p className="mt-0.5 text-sm font-semibold text-white">{lockdowns}</p>
              </div>
              <div>
                <p className="text-[10px] text-white/60">Critical</p>
                <p className="mt-0.5 text-sm font-semibold text-white">{criticalEvents}</p>
              </div>
            </div>
          </div>

          <div className="smoked-glass rounded-[24px] p-4 text-white">
            <div className="mb-2 flex items-center justify-between">
              <p className="text-xs font-semibold tracking-tight text-white">AI Telemetry</p>
              <span className="text-[10px] text-white/65">{avgLatency}ms</span>
            </div>
            <div className="grid grid-cols-3 gap-2 text-[11px]">
              <div>
                <p className="text-[10px] text-white/60">Requests</p>
                <p className="mt-0.5 text-sm font-semibold text-white">{totalAiRequests}</p>
              </div>
              <div>
                <p className="text-[10px] text-white/60">Fallback</p>
                <p className="mt-0.5 text-sm font-semibold text-white">{fallbackRate}%</p>
              </div>
              <div>
                <p className="text-[10px] text-white/60">Tokens</p>
                <p className="mt-0.5 text-sm font-semibold text-white">{totalTokens.toLocaleString()}</p>
              </div>
            </div>
          </div>
        </div>

        <div className="grid gap-4 sm:grid-cols-2 2xl:grid-cols-4">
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
          accent={EMERALD}
          sub={`${Math.round((awaitingReview / Math.max(1, totalIncidents)) * 100)}% of total`}
          progress={(awaitingReview / Math.max(1, totalIncidents)) * 100}
          spark={reviewStages.map((stage) => stage.value)}
          delay={90}
        />
        <StatCard
          label="Guard online"
          value={onlineDevices}
          icon={<Smartphone className="h-5 w-5" />}
          accent={EMERALD}
          sub={`${guardDevices.length} registered`}
          progress={(onlineDevices / Math.max(1, guardDevices.length)) * 100}
          spark={severityDaily.map((d) => d.info + d.warning + d.critical)}
          delay={140}
        />
        <StatCard
          label="AI requests"
          value={totalAiRequests}
          icon={<Bot className="h-5 w-5" />}
          accent={EMERALD}
          sub={`${fallbackRate}% fallback`}
          progress={Math.min(100, totalAiRequests ? 100 - fallbackRate : 0)}
          spark={daily.map((_, idx) => Math.max(0, totalAiRequests ? Math.round((totalAiRequests / Math.max(1, daily.length)) * (0.7 + ((idx % 3) * 0.2))) : 0))}
          delay={190}
        />
      </div>

      <div className="grid items-stretch gap-4 lg:grid-cols-2">
        <Panel
          title="Incident volume"
          icon={<Activity className="h-4 w-4" />}
          delay={80}
          action={
            <div className="flex items-center gap-2">
              <span className="hidden rounded-full bg-[#5F7562]/12 px-2.5 py-1 text-[10px] font-medium text-[#4E6351] sm:inline-flex">
                {todayIncidents} today
              </span>
              <div className="flex rounded-lg border border-[#1F2421]/[0.09] bg-white/50 p-0.5">
                {([7, 14, 30] as const).map((value) => (
                  <button
                    key={value}
                    onClick={() => setRange(value)}
                    className={`rounded-md px-2 py-1 text-[10px] font-medium transition ${
                      range === value
                        ? "bg-[#5F7562] text-[#FAFBF9]"
                        : "text-[#5F6862] hover:text-[#1F2421]"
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
                  tick={{ fill: "#434C46", fontSize: 10 }}
                  axisLine={false}
                  tickLine={false}
                  interval="preserveStartEnd"
                />
                <YAxis
                  allowDecimals={false}
                  tick={{ fill: "#434C46", fontSize: 10 }}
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
                  isAnimationActive={false}
                  dot={false}
                  activeDot={{ r: 4, fill: EMERALD, stroke: "#FFFFFF", strokeWidth: 2 }}
                />
              </AreaChart>
            </ResponsiveContainer>
          </div>
          <div className="mt-2 flex items-center justify-between text-[10px] text-[#78817B]">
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
            <span className="rounded-full bg-[#5F7562]/12 px-2.5 py-1 text-[10px] font-medium text-[#4E6351]">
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
          <div className="mt-3 grid grid-cols-3 gap-2 border-t border-[#1F2421]/[0.08] pt-3 text-[11px]">
            <div className="rounded-lg bg-white/60 px-2.5 py-1.5">
              <p className="text-[10px] text-[#434C46]">Active</p>
              <p className="font-semibold text-[#141815]">{dashboard.metrics.active_incidents}</p>
            </div>
            <div className="rounded-lg bg-white/60 px-2.5 py-1.5">
              <p className="text-[10px] text-[#434C46]">Waiting</p>
              <p className="font-semibold text-[#8C6226]">{awaitingReview}</p>
            </div>
            <div className="rounded-lg bg-white/60 px-2.5 py-1.5">
              <p className="text-[10px] text-[#434C46]">Closed</p>
              <p className="font-semibold text-[#3F5342]">{dashboard.metrics.closed_incidents}</p>
            </div>
          </div>
        </Panel>
      </div>

      <div className="grid items-stretch gap-4 md:grid-cols-2">
        <Panel
          title="Fleet posture"
          icon={<ShieldCheck className="h-4 w-4" />}
          delay={180}
          action={
            <span className="rounded-full bg-[#7A8569]/12 px-2.5 py-1 text-[10px] font-medium text-[#5B654B]">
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
          <div className="mt-3 grid grid-cols-3 gap-2 border-t border-[#1F2421]/[0.08] pt-3 text-[11px]">
            <div className="rounded-lg bg-white/60 px-2.5 py-1.5">
              <p className="text-[10px] text-[#434C46]">Online</p>
              <p className="font-semibold text-[#3F5342]">{onlineDevices}</p>
            </div>
            <div className="rounded-lg bg-white/60 px-2.5 py-1.5">
              <p className="text-[10px] text-[#434C46]">Lockdown</p>
              <p className="font-semibold text-[#9E3B3B]">{lockdowns}</p>
            </div>
            <div className="rounded-lg bg-white/60 px-2.5 py-1.5">
              <p className="text-[10px] text-[#434C46]">Registered</p>
              <p className="font-semibold text-[#141815]">{guardDevices.length}</p>
            </div>
          </div>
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
                    tick={{ fill: "#5F6862", fontSize: 10 }}
                    axisLine={false}
                    tickLine={false}
                    tickFormatter={(value: string) => pretty(value)}
                  />
                  <Tooltip
                    contentStyle={TOOLTIP_STYLE}
                    labelStyle={TOOLTIP_LABEL_STYLE}
                    itemStyle={TOOLTIP_ITEM_STYLE}
                    cursor={{ fill: "rgba(31,36,33,0.04)" }}
                  />
                  <Bar
                    dataKey="value"
                    name="Incidents"
                    fill={EMERALD}
                    radius={[0, 7, 7, 0]}
                    barSize={13}
                    background={{ fill: "rgba(31,36,33,0.04)" }}
                    isAnimationActive={false}
                  >
                    {categoryData.map((item) => (
                      <Cell key={item.name} fill={item.color} />
                    ))}
                    <LabelList dataKey="value" position="right" fill="#5F6862" fontSize={10} />
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>
          )}
        </Panel>
      </div>

      <div className="grid items-stretch gap-4 lg:grid-cols-2">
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
                    background={{ fill: "rgba(31,36,33,0.06)" }}
                    dataKey="value"
                    cornerRadius={20}
                    isAnimationActive={false}
                  />
                </RadialBarChart>
              </ResponsiveContainer>
              <div className="pointer-events-none absolute inset-0 flex flex-col items-center justify-center">
                <AnimatedNumber
                  value={fallbackRate}
                  suffix="%"
                  className="text-xl font-semibold text-[#1F2421]"
                />
                <p className="text-[8px] font-semibold uppercase tracking-[0.16em] text-[#78817B]">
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
                  className="flex items-center justify-between rounded-lg bg-white/50 px-2.5 py-1.5 text-[11px]"
                >
                  <span className="text-[#5F6862]">{row.label}</span>
                  <span className="font-medium text-[#1F2421]">{row.value}</span>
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

        <Panel
          title="Guard event pulse"
          icon={<Zap className="h-4 w-4" />}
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
                  tick={{ fill: "#434C46", fontSize: 10 }}
                  axisLine={false}
                  tickLine={false}
                  interval="preserveStartEnd"
                />
                <YAxis
                  allowDecimals={false}
                  tick={{ fill: "#434C46", fontSize: 10 }}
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
                <Bar dataKey="info" name="Info" stackId="severity" fill={CYAN} barSize={18} isAnimationActive={false} />
                <Bar dataKey="warning" name="Warning" stackId="severity" fill={AMBER} barSize={18} isAnimationActive={false} />
                <Bar
                  dataKey="critical"
                  name="Critical"
                  stackId="severity"
                  fill={ROSE}
                  radius={[5, 5, 0, 0]}
                  barSize={18}
                  isAnimationActive={false}
                />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Panel>
      </div>

      <div className="grid items-stretch gap-4 lg:grid-cols-2">
        <Panel
          title="Review funnel"
          icon={<CheckCircle2 className="h-4 w-4" />}
          delay={340}
          action={
            <span className="rounded-full bg-[#B58A42]/10 px-2.5 py-1 text-[10px] font-medium text-[#8C6226]">
              {awaitingReview} waiting
            </span>
          }
        >
          <div className="space-y-3">
            {reviewStages.map((stage) => (
              <div key={stage.label}>
                <div className="mb-1 flex items-center justify-between text-[11px]">
                  <span className="text-[#5F6862]">{stage.label}</span>
                  <span className="font-medium text-[#1F2421]">{stage.value}</span>
                </div>
                <div className="h-1.5 overflow-hidden rounded-full bg-[#1F2421]/[0.07]">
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
            className="btn-ghost mt-4 w-full py-2 text-[11px] text-[#4E6351]"
          >
            Open review queue <ArrowUpRight className="h-3 w-3" />
          </button>
        </Panel>

        <Panel
          title="Case-file pipeline"
          icon={<FileText className="h-4 w-4" />}
          delay={360}
          action={
            <span className="rounded-full bg-[#7A7782]/12 px-2.5 py-1 text-[10px] font-medium text-[#5A5762]">
              {Math.round((aiEnhancedFiles / Math.max(1, totalCaseFiles)) * 100)}% AI
            </span>
          }
        >
          {totalCaseFiles === 0 ? (
            <EmptyChart label="No case files have synced yet." />
          ) : (
            <div className="space-y-4">
              <div className="flex items-end justify-between">
                <p className="text-3xl font-semibold tracking-tight text-[#1F2421]">
                  <AnimatedNumber value={totalCaseFiles} />
                  <span className="ml-1 text-xs font-normal text-[#78817B]">drafts</span>
                </p>
                <button
                  onClick={() => onNavigate("casefiles")}
                  className="flex items-center gap-1 text-[11px] font-medium text-[#4E6351] hover:underline"
                >
                  Open queue <ArrowUpRight className="h-3 w-3" />
                </button>
              </div>
              <div className="flex h-2.5 overflow-hidden rounded-full bg-[#1F2421]/[0.06]">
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
                    className="flex items-center justify-between rounded-lg bg-white/50 px-3 py-2 text-[11px]"
                  >
                    <span className="flex items-center gap-2 text-[#5F6862]">
                      <span className="h-1.5 w-1.5 rounded-full" style={{ background: item.color }} />
                      {pretty(item.name)}
                    </span>
                    <span className="font-medium text-[#1F2421]">{item.value}</span>
                  </div>
                ))}
              </div>
              {caseFiles[0] && (
                <button
                  onClick={() => onOpenCaseFile(caseFiles[0].incident_id)}
                  className="flex w-full items-center justify-between rounded-xl border border-[#1F2421]/[0.08] bg-white/45 px-3 py-2.5 text-left transition hover:border-[#5F7562]/30"
                >
                  <span className="min-w-0">
                    <span className="block truncate text-[11px] font-medium text-[#1F2421]">
                      {caseFiles[0].incident_title}
                    </span>
                    <span className="text-[10px] text-[#78817B]">
                      Latest draft • v{caseFiles[0].version}
                    </span>
                  </span>
                  <ArrowUpRight className="h-3.5 w-3.5 shrink-0 text-[#4E6351]" />
                </button>
              )}
            </div>
          )}
        </Panel>
      </div>

      <div className="grid items-stretch gap-4 lg:grid-cols-2">
        <Panel title="Command outcomes" icon={<Send className="h-4 w-4" />} delay={400}>
          <Donut
            data={commandData}
            centerValue={commands.length}
            centerLabel="commands"
            emptyLabel="No Guard commands have been queued yet."
          />
          <div className="mt-3 grid grid-cols-2 gap-2 text-[11px]">
            <div className="rounded-lg bg-white/50 px-3 py-2">
              <p className="text-[#78817B]">Pending</p>
              <p className="mt-0.5 font-semibold text-[#8C6226]">{pendingCommands}</p>
            </div>
            <div className="rounded-lg bg-white/50 px-3 py-2">
              <p className="text-[#78817B]">Acknowledged</p>
              <p className="mt-0.5 font-semibold text-[#4E6351]">{acknowledgedCommands}</p>
            </div>
          </div>
        </Panel>

        <Panel
          title="Guard fleet"
          icon={<Smartphone className="h-4 w-4" />}
          delay={420}
          action={
            <button
              onClick={() => onNavigate("guard")}
              className="text-[10px] font-medium text-[#4E6351] hover:underline"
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
                    className="rounded-xl border border-[#1F2421]/[0.08] bg-white/45 p-3 transition hover:border-[#5F7562]/25"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="flex min-w-0 items-center gap-2.5">
                        <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-white/60 text-[#5F6862]">
                          <Smartphone className="h-4 w-4" />
                        </div>
                        <div className="min-w-0">
                          <p className="truncate text-xs font-medium text-[#1F2421]">
                            {device.label}
                          </p>
                          <p className="truncate text-[10px] text-[#78817B]">
                            {device.user_name || device.user_email || "Unassigned"}
                          </p>
                        </div>
                      </div>
                      <span
                        className={`shrink-0 rounded-full px-2 py-0.5 text-[9px] font-semibold ${
                          device.lockdown_active
                            ? "bg-[#B55858]/15 text-[#8C2F2F]"
                            : device.online
                              ? "bg-[#5F7562]/12 text-[#4E6351]"
                              : "bg-white/60 text-[#78817B]"
                        }`}
                      >
                        {device.lockdown_active ? "Lockdown" : device.online ? "Online" : "Offline"}
                      </span>
                    </div>
                    <div className="mt-3 flex items-center gap-2">
                      <span className="w-8 text-[10px] text-[#78817B]">{battery}%</span>
                      <div className="h-1 flex-1 overflow-hidden rounded-full bg-[#1F2421]/[0.06]">
                        <div
                          className="bar-grow h-full rounded-full"
                          style={{ width: `${battery}%`, background: batteryColor }}
                        />
                      </div>
                      <span className="text-[10px] text-[#78817B]">
                        {device.armed ? "Armed" : "Disarmed"}
                      </span>
                    </div>
                    <div className="mt-2 flex items-center justify-between text-[9px] text-[#78817B]">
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
      </div>

      <div className="grid items-stretch gap-4 lg:grid-cols-2">
        <Panel title="Recent incidents" icon={<FileWarning className="h-4 w-4" />} delay={460}>
          {recentIncidents.length === 0 ? (
            <EmptyChart label="No incidents have been reported yet." />
          ) : (
            <div className="divide-y divide-[#1F2421]/[0.08]">
              {recentIncidents.map((incident) => (
                <button
                  key={incident.id}
                  onClick={() => onNavigate("incidents")}
                  className="flex w-full items-center gap-2.5 py-2.5 text-left transition hover:bg-white/45"
                >
                  <span
                    className="h-1.5 w-1.5 shrink-0 rounded-full"
                    style={{ background: STATUS_COLORS[incident.status] || MUTED }}
                  />
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-xs font-medium text-[#1F2421]">
                      {incident.title}
                    </p>
                    <p className="mt-0.5 truncate text-[10px] text-[#78817B]">
                      {pretty(incident.category)} • {incident.device_brand || "Device n/a"}
                    </p>
                  </div>
                  <span className="shrink-0 text-[9px] text-[#78817B]">
                    {now ? relativeTime(incident.occurred_at, now) : ""}
                  </span>
                </button>
              ))}
            </div>
          )}
          <button
            onClick={() => onNavigate("incidents")}
            className="btn-ghost mt-3 w-full py-2 text-[11px] text-[#4E6351]"
          >
            Open queue <ArrowUpRight className="h-3 w-3" />
          </button>
        </Panel>

        <Panel
          title="Live activity"
          icon={<Activity className="h-4 w-4" />}
          delay={480}
          action={
            <span className="flex items-center gap-1.5 rounded-full bg-[#5F7562]/12 px-2.5 py-1 text-[10px] font-medium text-[#4E6351]">
              <span className="h-1.5 w-1.5 animate-pulse rounded-full bg-[#5F7562]" />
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
                    className="group relative flex gap-3 rounded-xl px-2 py-2.5 transition hover:bg-white/60"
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
                      <span className="absolute left-[21px] top-9 h-[calc(100%-1.5rem)] w-px bg-[#1F2421]/[0.06]" />
                    )}
                    <div className="min-w-0 flex-1">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <p className="truncate text-xs font-medium text-[#1F2421]">{item.title}</p>
                        <span className="shrink-0 text-[10px] text-[#78817B]">
                          {now ? relativeTime(item.at, now) : ""}
                        </span>
                      </div>
                      <p className="mt-0.5 line-clamp-1 text-[11px] text-[#5F6862]">
                        {item.detail}
                      </p>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </Panel>
      </div>

      <Panel
        title="System health"
        icon={<ShieldCheck className="h-4 w-4" />}
        delay={520}
        action={
          <span className="rounded-full bg-[#5F7562]/12 px-2.5 py-1 font-mono text-[10px] font-medium text-[#4E6351]">
            ML {dashboard.system_health.ml_model_version}
          </span>
        }
      >
        <div className="grid gap-2.5 sm:grid-cols-2 lg:grid-cols-4">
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
              className="flex items-center justify-between rounded-xl border border-[#1F2421]/[0.07] bg-white/55 px-3.5 py-2.5 text-[11px]"
            >
              <span className="flex items-center gap-2 text-[#5F6862]">
                <span
                  className={`h-2 w-2 rounded-full ${row.ok ? "bg-[#5F7562]" : "bg-[#B55858]"}`}
                />
                {row.label}
              </span>
              <span className="font-semibold text-[#1F2421]">{row.value}</span>
            </div>
          ))}
        </div>
      </Panel>
      </div>

      {/* Right Floating Milky-White Inspector Panel */}
      <aside className="panel space-y-5 p-5 xl:sticky xl:top-5">
        <div className="flex items-center justify-between gap-2">
          <div className="flex flex-1 items-center gap-1 rounded-full bg-[#1F2421]/[0.06] p-1">
            <button
              onClick={() => setInspectorTab("statistics")}
              className={`flex-1 rounded-full px-3 py-1.5 text-xs font-semibold transition ${
                inspectorTab === "statistics"
                  ? "bg-[#141614] text-white shadow-sm"
                  : "text-[#5F6862] hover:text-[#1F2421]"
              }`}
            >
              Statistics
            </button>
            <button
              onClick={() => setInspectorTab("activity")}
              className={`flex-1 rounded-full px-3 py-1.5 text-xs font-semibold transition ${
                inspectorTab === "activity"
                  ? "bg-[#141614] text-white shadow-sm"
                  : "text-[#5F6862] hover:text-[#1F2421]"
              }`}
            >
              Activity
            </button>
          </div>
        </div>

        {inspectorTab === "statistics" ? (
          <div className="space-y-4">
            <div className="divide-y divide-[#1F2421]/[0.07] rounded-2xl bg-white/50 px-3.5 py-1">
              <div className="flex items-center justify-between py-2.5 text-xs">
                <span className="text-[#5F6862]">Total Incidents</span>
                <span className="font-semibold text-[#1F2421]">{totalIncidents}</span>
              </div>
              <div className="flex items-center justify-between py-2.5 text-xs">
                <span className="text-[#5F6862]">Awaiting Review</span>
                <span className="font-semibold text-[#1F2421]">{awaitingReview}</span>
              </div>
              <div className="flex items-center justify-between py-2.5 text-xs">
                <span className="text-[#5F6862]">Closed Incidents</span>
                <span className="font-semibold text-[#1F2421]">{dashboard.metrics.closed_incidents}</span>
              </div>
              <div className="flex items-center justify-between py-2.5 text-xs">
                <span className="text-[#5F6862]">Case Files</span>
                <span className="font-semibold text-[#1F2421]">{totalCaseFiles}</span>
              </div>
            </div>

            <div className="grid grid-cols-2 gap-3">
              <div className="panel-soft flex flex-col items-center p-3.5 text-center">
                <p className="text-[11px] font-medium text-[#5F6862]">Integrity</p>
                <div className="relative my-2.5 flex h-20 w-20 items-center justify-center">
                  <div
                    className="absolute inset-0 rounded-full"
                    style={{
                      background: `conic-gradient(#5F7562 ${integrity * 3.6}deg, rgba(31,36,33,0.08) ${integrity * 3.6}deg)`,
                    }}
                  />
                  <div className="absolute inset-[6px] rounded-full bg-white/85" />
                  <span className="relative text-base font-semibold text-[#1F2421]">{integrity}%</span>
                </div>
                <p className="text-[10px] text-[#78817B]">
                  {onlineDevices}/{guardDevices.length} online
                </p>
              </div>

              <div className="panel-soft flex flex-col items-center p-3.5 text-center">
                <p className="text-[11px] font-medium text-[#5F6862]">AI Live</p>
                <div className="relative my-2.5 flex h-20 w-20 items-center justify-center">
                  <div
                    className="absolute inset-0 rounded-full"
                    style={{
                      background: `conic-gradient(#7A8569 ${aiLiveRatio * 3.6}deg, rgba(31,36,33,0.08) ${aiLiveRatio * 3.6}deg)`,
                    }}
                  />
                  <div className="absolute inset-[6px] rounded-full bg-white/85" />
                  <span className="relative text-base font-semibold text-[#1F2421]">{aiLiveRatio}%</span>
                </div>
                <p className="text-[10px] text-[#78817B]">{totalAiRequests} requests</p>
              </div>
            </div>

            <div className="panel-soft space-y-2.5 p-3.5">
              <div className="flex items-center justify-between text-xs">
                <span className="font-semibold text-[#1F2421]">Incident Mix</span>
                <span className="text-[10px] text-[#78817B]">Total {totalIncidents}</span>
              </div>
              {statusData.length === 0 ? (
                <p className="text-[11px] text-[#78817B]">No incidents recorded.</p>
              ) : (
                <div className="space-y-2">
                  {statusData.slice(0, 5).map((item) => {
                    const pct = totalIncidents ? Math.round((item.value / totalIncidents) * 100) : 0;
                    return (
                      <div key={item.name} className="space-y-1 text-[11px]">
                        <div className="flex items-center justify-between">
                          <span className="truncate text-[#5F6862]">{pretty(item.name)}</span>
                          <span className="font-medium text-[#1F2421]">{pct}%</span>
                        </div>
                        <div className="h-1.5 overflow-hidden rounded-full bg-[#1F2421]/[0.07]">
                          <div
                            className="h-full rounded-full"
                            style={{ width: `${pct}%`, background: item.color }}
                          />
                        </div>
                      </div>
                    );
                  })}
                </div>
              )}
            </div>
          </div>
        ) : (
          <div className="space-y-3">
            <p className="text-[11px] font-semibold uppercase tracking-[0.14em] text-[#78817B]">
              Recent Signals
            </p>
            {timeline.length === 0 ? (
              <p className="text-xs text-[#78817B]">No recent signals.</p>
            ) : (
              <div className="divide-y divide-[#1F2421]/[0.07]">
                {timeline.map((item) => (
                  <div key={item.id} className="py-2.5">
                    <p className="truncate text-xs font-medium text-[#1F2421]">{item.title}</p>
                    <p className="mt-0.5 truncate text-[10px] text-[#78817B]">
                      {item.detail} • {now ? relativeTime(item.at, now) : ""}
                    </p>
                  </div>
                ))}
              </div>
            )}
          </div>
        )}
      </aside>
    </div>
  );
}
