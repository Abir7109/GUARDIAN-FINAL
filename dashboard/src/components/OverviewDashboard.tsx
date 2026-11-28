"use client";

import React, { useEffect, useMemo, useState } from "react";
import {
  Activity,
  ArrowUpRight,
  Bot,
  Clock3,
  FileText,
  FileWarning,
  Gauge,
  Map as MapIcon,
  Radio,
  Send,
  ShieldAlert,
  ShieldCheck,
  Smartphone,
  Sparkles,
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
import type {
  AdminGuardDevice,
  AdminGuardEvent,
  AdminIncident,
  AIMonitoring,
  AuditLogEntry,
  CaseFileListItem,
  DashboardResponse,
  GuardCommand,
} from "@/lib/api";
import type { TabId } from "@/lib/navigation";

const LIME = "#B6FF55";
const CYAN = "#5EEAD4";
const BLUE = "#60A5FA";
const VIOLET = "#A78BFA";
const AMBER = "#FBBF24";
const RED = "#F87171";
const ORANGE = "#FB923C";
const MUTED = "#9CA3AF";
const GRID = "rgba(255,255,255,0.055)";

const PALETTE = [LIME, CYAN, BLUE, VIOLET, AMBER, ORANGE, RED];

const STATUS_COLORS: Record<string, string> = {
  active: LIME,
  submitted_for_review: AMBER,
  under_review: BLUE,
  additional_info_requested: ORANGE,
  approved: CYAN,
  closed: VIOLET,
  rejected: RED,
  pending: "#71717A",
};

const CASE_COLORS: Record<string, string> = {
  ai_enhanced: LIME,
  on_device_draft: AMBER,
  manual_draft: BLUE,
  pending: "#71717A",
};

const TOOLTIP_STYLE = {
  backgroundColor: "#0B0B0B",
  border: "1px solid rgba(255,255,255,0.12)",
  borderRadius: 12,
  boxShadow: "0 18px 40px -18px rgba(0,0,0,0.9)",
  fontSize: 12,
  padding: "10px 12px",
};

const TOOLTIP_LABEL_STYLE = { color: MUTED, fontSize: 11, marginBottom: 4 };
const TOOLTIP_ITEM_STYLE = { color: "#F5F7F2", fontSize: 12 };

type Tone = "lime" | "cyan" | "blue" | "violet" | "amber" | "red" | "gray";

const TONE_STYLES: Record<Tone, { color: string; background: string; border: string }> = {
  lime: { color: LIME, background: "rgba(182,255,85,0.10)", border: "rgba(182,255,85,0.24)" },
  cyan: { color: CYAN, background: "rgba(94,234,212,0.10)", border: "rgba(94,234,212,0.24)" },
  blue: { color: BLUE, background: "rgba(96,165,250,0.10)", border: "rgba(96,165,250,0.24)" },
  violet: { color: VIOLET, background: "rgba(167,139,250,0.10)", border: "rgba(167,139,250,0.24)" },
  amber: { color: AMBER, background: "rgba(251,191,36,0.10)", border: "rgba(251,191,36,0.24)" },
  red: { color: RED, background: "rgba(248,113,113,0.10)", border: "rgba(248,113,113,0.24)" },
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
    const duration = 900;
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
      <polygon
        points={`0,32 ${points} 100,32`}
        fill={color}
        fillOpacity={0.08}
      />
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

function ProgressBar({ value, color }: { value: number; color: string }) {
  return (
    <div className="h-1.5 w-full overflow-hidden rounded-full bg-white/[0.06]">
      <div
        className="bar-grow h-full rounded-full"
        style={{
          width: `${Math.max(value > 0 ? 3 : 0, Math.min(100, value))}%`,
          background: `linear-gradient(90deg, ${color}, ${color}55)`,
          boxShadow: `0 0 12px ${color}33`,
        }}
      />
    </div>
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
      className={`chart-card animate-fade-up p-5 ${className}`}
      style={{ animationDelay: `${delay}ms` }}
    >
      <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2.5">
          <div className="icon-chip">{icon}</div>
          <h3 className="text-sm font-semibold tracking-tight text-[#F5F7F2]">{title}</h3>
        </div>
        {action}
      </div>
      {children}
    </section>
  );
}

function KpiCard({
  label,
  value,
  icon,
  accent,
  badge,
  sub,
  progress,
  spark,
  delay,
}: {
  label: string;
  value: number;
  icon: React.ReactNode;
  accent: string;
  badge: string;
  sub: React.ReactNode;
  progress: number;
  spark?: number[];
  delay: number;
}) {
  return (
    <div
      className="kpi-card animate-fade-up relative overflow-hidden p-5"
      style={{ animationDelay: `${delay}ms` }}
    >
      <div
        className="pointer-events-none absolute -right-10 -top-12 h-32 w-32 rounded-full blur-3xl"
        style={{ background: accent, opacity: 0.16 }}
      />
      <div className="relative flex items-start justify-between gap-3">
        <div
          className="flex h-10 w-10 items-center justify-center rounded-xl"
          style={{ color: accent, background: `${accent}14`, boxShadow: `inset 0 0 0 1px ${accent}22` }}
        >
          {icon}
        </div>
        <span className="rounded-full border border-white/[0.08] bg-white/[0.03] px-2 py-0.5 text-[9px] font-semibold uppercase tracking-[0.14em] text-[#8A8F98]">
          {badge}
        </span>
      </div>
      <p className="relative mt-4 text-[10px] font-semibold uppercase tracking-[0.16em] text-[#8A8F98]">
        {label}
      </p>
      <div className="relative mt-1 flex items-end justify-between gap-3">
        <AnimatedNumber
          value={value}
          className="text-3xl font-semibold tracking-tight text-[#F5F7F2]"
        />
        <p className="pb-1 text-right text-[11px] leading-4 text-[#8A8F98]">{sub}</p>
      </div>
      {spark && <div className="relative mt-2"><Sparkline values={spark} color={accent} /></div>}
      <div className="relative mt-3">
        <ProgressBar value={progress} color={accent} />
      </div>
    </div>
  );
}

function EmptyChart({ label }: { label: string }) {
  return (
    <div className="flex h-[210px] flex-col items-center justify-center gap-3 text-center">
      <div className="flex h-14 w-14 items-center justify-center rounded-full border border-dashed border-white/10 bg-white/[0.02]">
        <Activity className="h-5 w-5 text-[#4B5563]" />
      </div>
      <p className="max-w-[180px] text-[11px] text-[#6B7280]">{label}</p>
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
            className="text-3xl font-semibold tracking-tight text-[#F5F7F2]"
          />
          <p className="mt-0.5 text-[9px] font-semibold uppercase tracking-[0.18em] text-[#6B7280]">
            {centerLabel}
          </p>
        </div>
      </div>
      {total === 0 ? (
        <p className="mt-3 text-center text-[10px] text-[#4B5563]">{emptyLabel}</p>
      ) : (
        <div className="mt-3 grid grid-cols-2 gap-x-3 gap-y-2">
          {data.map((item) => (
            <div key={item.name} className="flex items-center justify-between gap-2 text-[11px]">
              <span className="flex min-w-0 items-center gap-1.5 text-[#9CA3AF]">
                <span
                  className="h-1.5 w-1.5 shrink-0 rounded-full"
                  style={{ background: item.color }}
                />
                <span className="truncate">{pretty(item.name)}</span>
              </span>
              <span className="font-medium text-[#F5F7F2]">{item.value}</span>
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
  onNavigate,
  onOpenCaseFile,
}: Props) {
  const [now, setNow] = useState<number | null>(null);
  const [range, setRange] = useState<7 | 14 | 30>(14);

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
      { name: "Lockdown", value: lockdown, color: RED },
      { name: "Armed", value: armed, color: LIME },
      { name: "Online", value: online, color: CYAN },
      { name: "Offline", value: offline, color: "#3F3F46" },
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
          ? LIME
          : name === "pending" || name === "delivered"
            ? AMBER
            : name === "failed" || name === "expired"
              ? RED
              : name === "cancelled"
                ? "#71717A"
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
      { label: "New / active", value: stage(["active"]), color: LIME },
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
        detail: event.note || `${pretty(event.actor_role)} update on incident ${event.incident_id.slice(0, 8)}`,
        at: event.timestamp,
        tone: "lime",
      });
    }
    for (const event of guardEvents.slice(0, 12)) {
      items.push({
        id: `guard-${event.id}`,
        title: pretty(event.event_type),
        detail: event.note,
        at: event.occurred_at,
        tone:
          event.severity === "critical" ? "red" : event.severity === "warning" ? "amber" : "cyan",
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
      <section className="hero-card animate-fade-up relative overflow-hidden rounded-2xl p-6 md:p-8">
        <div className="pointer-events-none absolute -right-20 -top-24 h-72 w-72 rounded-full bg-[#B6FF55]/15 blur-3xl" />
        <div className="pointer-events-none absolute -bottom-28 left-1/3 h-64 w-64 rounded-full bg-[#60A5FA]/10 blur-3xl" />
        <div className="relative flex flex-col gap-6 xl:flex-row xl:items-center xl:justify-between">
          <div className="max-w-2xl">
            <div className="flex flex-wrap items-center gap-2">
              <span className="inline-flex items-center gap-2 rounded-full border border-[#B6FF55]/25 bg-[#B6FF55]/10 px-3 py-1 text-[10px] font-semibold uppercase tracking-[0.18em] text-[#B6FF55]">
                <span className="relative flex h-2 w-2">
                  <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-[#B6FF55] opacity-60" />
                  <span className="relative inline-flex h-2 w-2 rounded-full bg-[#B6FF55]" />
                </span>
                Command center live
              </span>
              <StatusPill tone={activeEmergencies > 0 ? "red" : "gray"}>
                {activeEmergencies > 0
                  ? `${activeEmergencies} active ${activeEmergencies === 1 ? "emergency" : "emergencies"}`
                  : "No active emergencies"}
              </StatusPill>
            </div>

            <h2 className="mt-4 text-2xl font-semibold tracking-tight md:text-3xl">
              Command <span className="text-gradient">overview</span>
            </h2>

            <div className="mt-4 flex flex-wrap gap-2">
              <button
                onClick={() => onNavigate("live")}
                className="group flex items-center gap-2 rounded-xl bg-[#B6FF55] px-4 py-2.5 text-xs font-semibold text-[#050505] transition hover:brightness-105"
              >
                <MapIcon className="h-4 w-4" />
                Open live map
                <ArrowUpRight className="h-3.5 w-3.5 transition group-hover:translate-x-0.5 group-hover:-translate-y-0.5" />
              </button>
              <button
                onClick={() => onNavigate("incidents")}
                className="flex items-center gap-2 rounded-xl border border-white/10 bg-white/[0.04] px-4 py-2.5 text-xs font-medium text-[#F5F7F2] transition hover:border-[#B6FF55]/40 hover:bg-[#B6FF55]/10"
              >
                <FileWarning className="h-4 w-4 text-[#FBBF24]" />
                Review queue
                <span className="rounded-full bg-[#FBBF24]/15 px-1.5 py-0.5 text-[10px] text-[#FBBF24]">
                  {awaitingReview}
                </span>
              </button>
              <button
                onClick={() => onNavigate("casefiles")}
                className="flex items-center gap-2 rounded-xl border border-white/10 bg-white/[0.04] px-4 py-2.5 text-xs font-medium text-[#F5F7F2] transition hover:border-[#A78BFA]/40 hover:bg-[#A78BFA]/10"
              >
                <FileText className="h-4 w-4 text-[#A78BFA]" />
                Case files
              </button>
            </div>

            <div className="mt-4 flex flex-wrap gap-2">
              <StatusPill tone={databaseOk ? "lime" : "red"}>
                {databaseOk ? "Database connected" : "Database degraded"}
              </StatusPill>
              <StatusPill tone={groqReady || geminiReady ? "violet" : "amber"}>
                {groqReady || geminiReady ? "AI providers ready" : "Deterministic fallback"}
              </StatusPill>
            </div>
          </div>

          <div className="flex shrink-0 items-center gap-5">
            <div className="relative flex h-40 w-40 items-center justify-center">
              <div
                className="absolute inset-0 rounded-full transition-all duration-1000"
                style={{
                  background: `conic-gradient(${LIME} ${integrity * 3.6}deg, rgba(255,255,255,0.06) ${integrity * 3.6}deg)`,
                  filter: "drop-shadow(0 0 18px rgba(182,255,85,0.16))",
                }}
              />
              <div className="absolute inset-[9px] rounded-full bg-[#0A0A0A]" />
              <div className="relative text-center">
                <p className="text-4xl font-semibold tracking-tight text-[#F5F7F2]">
                  <AnimatedNumber value={integrity} />
                </p>
                <p className="mt-1 text-[9px] font-semibold uppercase tracking-[0.2em] text-[#6B7280]">
                  Integrity
                </p>
                <p className="mt-1 text-[10px] text-[#B6FF55]">
                  {integrity >= 90 ? "Excellent" : integrity >= 70 ? "Stable" : "Attention"}
                </p>
              </div>
            </div>
            <div className="hidden space-y-3 sm:block">
              <div>
                <p className="text-[10px] uppercase tracking-[0.16em] text-[#6B7280]">Fleet online</p>
                <p className="mt-0.5 text-lg font-semibold text-[#F5F7F2]">
                  {onlineDevices}
                  <span className="text-xs text-[#6B7280]">/{guardDevices.length}</span>
                </p>
              </div>
              <div>
                <p className="text-[10px] uppercase tracking-[0.16em] text-[#6B7280]">AI fallback</p>
                <p className="mt-0.5 text-lg font-semibold text-[#F5F7F2]">{fallbackRate}%</p>
              </div>
              <div>
                <p className="text-[10px] uppercase tracking-[0.16em] text-[#6B7280]">Critical signals</p>
                <p className="mt-0.5 text-lg font-semibold text-[#F87171]">{criticalEvents}</p>
              </div>
            </div>
          </div>
        </div>
      </section>

      <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-3">
        <KpiCard
          label="Total incidents"
          value={totalIncidents}
          icon={<FileWarning className="h-5 w-5" />}
          accent={LIME}
          badge="All time"
          sub={`${dashboard.metrics.active_incidents} active`}
          progress={100}
          spark={daily.map((point) => point.value)}
          delay={40}
        />
        <KpiCard
          label="Awaiting review"
          value={awaitingReview}
          icon={<Clock3 className="h-5 w-5" />}
          accent={AMBER}
          badge="Queue"
          sub={`${Math.round((awaitingReview / Math.max(1, totalIncidents)) * 100)}% of total`}
          progress={(awaitingReview / Math.max(1, totalIncidents)) * 100}
          delay={90}
        />
        <KpiCard
          label="Guard online"
          value={onlineDevices}
          icon={<Smartphone className="h-5 w-5" />}
          accent={CYAN}
          badge="Fleet"
          sub={`${guardDevices.length} registered`}
          progress={(onlineDevices / Math.max(1, guardDevices.length)) * 100}
          delay={140}
        />
        <KpiCard
          label="Active lockdowns"
          value={lockdowns}
          icon={<ShieldAlert className="h-5 w-5" />}
          accent={RED}
          badge="Critical"
          sub={`${criticalEvents} critical signals`}
          progress={(lockdowns / Math.max(1, guardDevices.length)) * 100}
          delay={190}
        />
        <KpiCard
          label="Case files"
          value={totalCaseFiles}
          icon={<FileText className="h-5 w-5" />}
          accent={VIOLET}
          badge="Drafts"
          sub={`${aiEnhancedFiles} AI enhanced`}
          progress={(aiEnhancedFiles / Math.max(1, totalCaseFiles)) * 100}
          delay={240}
        />
        <KpiCard
          label="Pending commands"
          value={pendingCommands}
          icon={<Radio className="h-5 w-5" />}
          accent={BLUE}
          badge="Guard"
          sub={`${acknowledgedCommands} acknowledged`}
          progress={(pendingCommands / Math.max(1, commands.length)) * 100}
          delay={290}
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
              <span className="hidden rounded-full bg-[#B6FF55]/10 px-2.5 py-1 text-[10px] font-medium text-[#B6FF55] sm:inline-flex">
                {todayIncidents} today
              </span>
              <div className="flex rounded-lg border border-white/[0.08] bg-white/[0.03] p-0.5">
                {([7, 14, 30] as const).map((value) => (
                  <button
                    key={value}
                    onClick={() => setRange(value)}
                    className={`rounded-md px-2 py-1 text-[10px] font-medium transition ${
                      range === value
                        ? "bg-[#B6FF55] text-[#050505]"
                        : "text-[#8A8F98] hover:text-[#F5F7F2]"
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
                    <stop offset="0%" stopColor={LIME} stopOpacity={0.42} />
                    <stop offset="100%" stopColor={LIME} stopOpacity={0} />
                  </linearGradient>
                </defs>
                <CartesianGrid stroke={GRID} strokeDasharray="4 6" vertical={false} />
                <XAxis
                  dataKey="label"
                  tick={{ fill: "#6B7280", fontSize: 10 }}
                  axisLine={false}
                  tickLine={false}
                  interval="preserveStartEnd"
                />
                <YAxis
                  allowDecimals={false}
                  tick={{ fill: "#6B7280", fontSize: 10 }}
                  axisLine={false}
                  tickLine={false}
                  width={34}
                />
                <Tooltip
                  contentStyle={TOOLTIP_STYLE}
                  labelStyle={TOOLTIP_LABEL_STYLE}
                  itemStyle={TOOLTIP_ITEM_STYLE}
                  cursor={{ stroke: LIME, strokeOpacity: 0.18 }}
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
                  stroke={LIME}
                  strokeWidth={2.4}
                  fill="url(#incidentFill)"
                  animationDuration={1100}
                  dot={false}
                  activeDot={{ r: 4, fill: LIME, stroke: "#050505", strokeWidth: 2 }}
                />
              </AreaChart>
            </ResponsiveContainer>
          </div>
          <div className="mt-2 flex items-center justify-between text-[10px] text-[#6B7280]">
            <span>avg {averageIncidents.toFixed(1)}/day</span>
            <span>
              {rangeTotal} incidents in {range} days
            </span>
          </div>
        </Panel>

        <Panel
          title="Incident status"
          icon={<Gauge className="h-4 w-4" />}
          delay={140}
          action={
            <span className="rounded-full bg-[#B6FF55]/10 px-2.5 py-1 text-[10px] font-medium text-[#B6FF55]">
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

      <div className="grid gap-5 lg:grid-cols-2 xl:grid-cols-3">
        <Panel
          title="Category mix"
          icon={<FileWarning className="h-4 w-4" />}
          delay={180}
        >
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
                    tick={{ fill: "#9CA3AF", fontSize: 10 }}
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
                    fill={LIME}
                    radius={[0, 7, 7, 0]}
                    barSize={13}
                    background={{ fill: "rgba(255,255,255,0.035)" }}
                    animationDuration={950}
                  >
                    {categoryData.map((item) => (
                      <Cell key={item.name} fill={item.color} />
                    ))}
                    <LabelList
                      dataKey="value"
                      position="right"
                      fill="#9CA3AF"
                      fontSize={10}
                    />
                  </Bar>
                </BarChart>
              </ResponsiveContainer>
            </div>
          )}
        </Panel>

        <Panel
          title="Guard fleet posture"
          icon={<ShieldCheck className="h-4 w-4" />}
          delay={220}
          action={
            <span className="rounded-full bg-[#5EEAD4]/10 px-2.5 py-1 text-[10px] font-medium text-[#5EEAD4]">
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
                  data={[{ name: "Fallback", value: fallbackRate, fill: LIME }]}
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
                  className="text-xl font-semibold text-[#F5F7F2]"
                />
                <p className="text-[8px] font-semibold uppercase tracking-[0.16em] text-[#6B7280]">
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
                  <span className="text-[#8A8F98]">{row.label}</span>
                  <span className="font-medium text-[#F5F7F2]">{row.value}</span>
                </div>
              ))}
            </div>
          </div>
          <div className="mt-4 flex flex-wrap gap-2">
            <StatusPill tone={groqReady ? "lime" : "gray"}>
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
          icon={<ShieldCheck className="h-4 w-4" />}
          className="xl:col-span-2"
          delay={300}
          action={
            <div className="flex flex-wrap gap-2">
              <StatusPill tone="cyan">Info</StatusPill>
              <StatusPill tone="amber">Warning</StatusPill>
              <StatusPill tone="red">Critical</StatusPill>
            </div>
          }
        >
          <div className="h-[240px] w-full">
            <ResponsiveContainer width="100%" height="100%">
              <BarChart data={severityDaily} margin={{ top: 8, right: 8, left: -22, bottom: 0 }}>
                <CartesianGrid stroke={GRID} strokeDasharray="4 6" vertical={false} />
                <XAxis
                  dataKey="label"
                  tick={{ fill: "#6B7280", fontSize: 10 }}
                  axisLine={false}
                  tickLine={false}
                  interval="preserveStartEnd"
                />
                <YAxis
                  allowDecimals={false}
                  tick={{ fill: "#6B7280", fontSize: 10 }}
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
                <Bar
                  dataKey="warning"
                  name="Warning"
                  stackId="severity"
                  fill={AMBER}
                  barSize={18}
                />
                <Bar
                  dataKey="critical"
                  name="Critical"
                  stackId="severity"
                  fill={RED}
                  radius={[5, 5, 0, 0]}
                  barSize={18}
                  animationDuration={950}
                />
              </BarChart>
            </ResponsiveContainer>
          </div>
        </Panel>

        <Panel
          title="Case-file pipeline"
          icon={<FileText className="h-4 w-4" />}
          delay={340}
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
                <p className="text-3xl font-semibold tracking-tight text-[#F5F7F2]">
                  <AnimatedNumber value={totalCaseFiles} />
                  <span className="ml-1 text-xs font-normal text-[#6B7280]">drafts</span>
                </p>
                <button
                  onClick={() => onNavigate("casefiles")}
                  className="flex items-center gap-1 text-[11px] font-medium text-[#B6FF55] hover:underline"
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
              <div className="space-y-2.5">
                {casePipeline.map((item) => (
                  <div key={item.name} className="flex items-center justify-between text-[11px]">
                    <span className="flex items-center gap-2 text-[#9CA3AF]">
                      <span
                        className="h-1.5 w-1.5 rounded-full"
                        style={{ background: item.color }}
                      />
                      {pretty(item.name)}
                    </span>
                    <span className="font-medium text-[#F5F7F2]">{item.value}</span>
                  </div>
                ))}
              </div>
              {caseFiles[0] && (
                <button
                  onClick={() => onOpenCaseFile(caseFiles[0].incident_id)}
                  className="mt-1 flex w-full items-center justify-between rounded-xl border border-white/[0.07] bg-white/[0.02] px-3 py-2 text-left transition hover:border-[#B6FF55]/30 hover:bg-[#B6FF55]/[0.04]"
                >
                  <span className="min-w-0">
                    <span className="block truncate text-[11px] font-medium text-[#F5F7F2]">
                      {caseFiles[0].incident_title}
                    </span>
                    <span className="text-[10px] text-[#6B7280]">
                      Latest draft • v{caseFiles[0].version}
                    </span>
                  </span>
                  <ArrowUpRight className="h-3.5 w-3.5 shrink-0 text-[#B6FF55]" />
                </button>
              )}
            </div>
          )}
        </Panel>
      </div>

      <div className="grid gap-5 xl:grid-cols-3">
        <Panel
          title="Review funnel"
          icon={<Gauge className="h-4 w-4" />}
          delay={360}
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
                  <span className="text-[#9CA3AF]">{stage.label}</span>
                  <span className="font-medium text-[#F5F7F2]">{stage.value}</span>
                </div>
                <div className="h-1.5 overflow-hidden rounded-full bg-white/[0.06]">
                  <div
                    className="bar-grow h-full rounded-full"
                    style={{
                      width: `${Math.max(stage.value > 0 ? 4 : 0, Math.min(100, (stage.value / Math.max(1, totalIncidents)) * 100))}%`,
                      background: `linear-gradient(90deg, ${stage.color}, ${stage.color}66)`,
                    }}
                  />
                </div>
              </div>
            ))}
          </div>
          <button
            onClick={() => onNavigate("incidents")}
            className="mt-4 flex w-full items-center justify-center gap-1.5 rounded-lg border border-white/[0.07] bg-white/[0.02] py-2 text-[11px] font-medium text-[#B6FF55] transition hover:border-[#B6FF55]/30 hover:bg-[#B6FF55]/[0.05]"
          >
            Open review queue <ArrowUpRight className="h-3 w-3" />
          </button>
        </Panel>

        <Panel
          title="Guard fleet"
          icon={<Smartphone className="h-4 w-4" />}
          className="xl:col-span-2"
          delay={380}
          action={
            <button
              onClick={() => onNavigate("guard")}
              className="text-[10px] font-medium text-[#B6FF55] hover:underline"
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
                const batteryColor =
                  battery <= 20 ? RED : battery <= 45 ? AMBER : LIME;
                return (
                  <div
                    key={device.id}
                    className="rounded-xl border border-white/[0.06] bg-white/[0.02] p-3 transition hover:border-[#B6FF55]/25"
                  >
                    <div className="flex items-start justify-between gap-2">
                      <div className="flex min-w-0 items-center gap-2.5">
                        <div className="flex h-8 w-8 shrink-0 items-center justify-center rounded-lg bg-white/[0.04] text-[#9CA3AF]">
                          <Smartphone className="h-4 w-4" />
                        </div>
                        <div className="min-w-0">
                          <p className="truncate text-xs font-medium text-[#F5F7F2]">
                            {device.label}
                          </p>
                          <p className="truncate text-[10px] text-[#6B7280]">
                            {device.user_name || device.user_email || "Unassigned"}
                          </p>
                        </div>
                      </div>
                      <span
                        className={`shrink-0 rounded-full px-2 py-0.5 text-[9px] font-semibold ${
                          device.lockdown_active
                            ? "bg-red-500/15 text-red-300"
                            : device.online
                              ? "bg-[#B6FF55]/10 text-[#B6FF55]"
                              : "bg-white/[0.04] text-[#6B7280]"
                        }`}
                      >
                        {device.lockdown_active ? "Lockdown" : device.online ? "Online" : "Offline"}
                      </span>
                    </div>
                    <div className="mt-3 flex items-center gap-2">
                      <span className="w-8 text-[10px] text-[#6B7280]">{battery}%</span>
                      <div className="h-1 flex-1 overflow-hidden rounded-full bg-white/[0.06]">
                        <div
                          className="bar-grow h-full rounded-full"
                          style={{ width: `${battery}%`, background: batteryColor }}
                        />
                      </div>
                      <span className="text-[10px] text-[#6B7280]">
                        {device.armed ? "Armed" : "Disarmed"}
                      </span>
                    </div>
                    <div className="mt-2 flex items-center justify-between text-[9px] text-[#4B5563]">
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

      <div className="grid gap-5 xl:grid-cols-3">
        <Panel
          title="Recent incidents"
          icon={<FileWarning className="h-4 w-4" />}
          className="xl:col-span-2"
          delay={400}
          action={
            <button
              onClick={() => onNavigate("incidents")}
              className="text-[10px] font-medium text-[#B6FF55] hover:underline"
            >
              View queue
            </button>
          }
        >
          {recentIncidents.length === 0 ? (
            <EmptyChart label="No incidents have been reported yet." />
          ) : (
            <div className="divide-y divide-white/[0.05]">
              {recentIncidents.map((incident) => (
                <button
                  key={incident.id}
                  onClick={() => onNavigate("incidents")}
                  className="flex w-full items-center gap-3 py-2.5 text-left transition hover:bg-white/[0.02]"
                >
                  <span
                    className="h-1.5 w-1.5 shrink-0 rounded-full"
                    style={{ background: STATUS_COLORS[incident.status] || MUTED }}
                  />
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-xs font-medium text-[#F5F7F2]">
                      {incident.title}
                    </p>
                    <p className="mt-0.5 text-[10px] text-[#6B7280]">
                      {pretty(incident.category)} • {incident.device_brand || "Device n/a"}
                      {incident.device_model ? ` ${incident.device_model}` : ""}
                    </p>
                  </div>
                  <span
                    className="shrink-0 rounded-full px-2 py-0.5 text-[9px] font-medium"
                    style={{
                      color: STATUS_COLORS[incident.status] || MUTED,
                      background: `${STATUS_COLORS[incident.status] || MUTED}14`,
                    }}
                  >
                    {pretty(incident.status)}
                  </span>
                  <span className="hidden w-14 shrink-0 text-right text-[10px] text-[#4B5563] sm:block">
                    {now ? relativeTime(incident.occurred_at, now) : ""}
                  </span>
                </button>
              ))}
            </div>
          )}
        </Panel>

        <Panel
          title="System health"
          icon={<ShieldCheck className="h-4 w-4" />}
          delay={420}
        >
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
                <span className="flex items-center gap-2 text-[#9CA3AF]">
                  <span
                    className={`h-1.5 w-1.5 rounded-full ${row.ok ? "bg-[#B6FF55]" : "bg-red-400"}`}
                  />
                  {row.label}
                </span>
                <span className="font-medium text-[#F5F7F2]">{row.value}</span>
              </div>
            ))}
          </div>
          <div className="mt-3 flex items-center justify-between rounded-lg border border-white/[0.06] px-3 py-2 text-[10px] text-[#6B7280]">
            <span>ML version</span>
            <span className="font-mono text-[#9CA3AF]">
              {dashboard.system_health.ml_model_version}
            </span>
          </div>
        </Panel>
      </div>

      <div className="grid gap-5 xl:grid-cols-3">
        <Panel
          title="Live activity"
          icon={<Activity className="h-4 w-4" />}
          className="xl:col-span-2"
          delay={380}
          action={
            <span className="flex items-center gap-1.5 rounded-full bg-[#B6FF55]/10 px-2.5 py-1 text-[10px] font-medium text-[#B6FF55]">
              <span className="h-1.5 w-1.5 animate-pulse rounded-full bg-[#B6FF55]" />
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
                        <p className="truncate text-xs font-medium text-[#F5F7F2]">{item.title}</p>
                        <span className="shrink-0 text-[10px] text-[#6B7280]">
                          {now ? relativeTime(item.at, now) : ""}
                        </span>
                      </div>
                      <p className="mt-0.5 line-clamp-1 text-[11px] text-[#8A8F98]">
                        {item.detail}
                      </p>
                    </div>
                  </div>
                );
              })}
            </div>
          )}
        </Panel>

        <Panel
          title="Command outcomes"
          icon={<Send className="h-4 w-4" />}
          delay={420}
        >
          <Donut
            data={commandData}
            centerValue={commands.length}
            centerLabel="commands"
            emptyLabel="No Guard commands have been queued yet."
          />
        </Panel>
      </div>
    </div>
  );
}
