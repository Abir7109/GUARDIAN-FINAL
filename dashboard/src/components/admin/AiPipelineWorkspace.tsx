"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import {
  Activity,
  ArrowRight,
  ArrowUpRight,
  Bot,
  CheckCircle2,
  ChevronRight,
  Database,
  FileText,
  GitBranch,
  LockKeyhole,
  MousePointerClick,
  Pause,
  Play,
  RefreshCw,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
  type LucideIcon,
} from "lucide-react";
import type {
  AIMonitoring,
  AIInteraction,
  AutopilotStatus,
  KnowledgeDoc,
} from "@/lib/api";
import {
  classNames,
  compactNumber,
  humanize,
  relativeTime,
} from "@/lib/admin-ui";
import type { TabId } from "@/lib/navigation";

type StageId = "signals" | "context" | "rag" | "router" | "trust" | "action";

type Stage = {
  id: StageId;
  step: string;
  title: string;
  desc: string;
  what: string;
  accent: string;
  icon: LucideIcon;
};

type ProviderInfo = {
  key: string;
  label: string;
  color: string;
  ready: boolean | null;
  calls: number;
  detail: string;
};

const STAGES: Stage[] = [
  {
    id: "signals",
    step: "01",
    title: "Request arrives",
    desc: "Guard events, cases and admin or autopilot asks.",
    what: "A phone Guard alert, a case update, or an admin or autopilot request starts the pipeline.",
    accent: "#5eead4",
    icon: Activity,
  },
  {
    id: "context",
    step: "02",
    title: "Hide private data",
    desc: "IMEI, phone and exact GPS are masked first.",
    what: "Guardian masks personal identifiers before any prompt leaves the server for an AI model.",
    accent: "#60a5fa",
    icon: LockKeyhole,
  },
  {
    id: "rag",
    step: "03",
    title: "Search trusted docs",
    desc: "Verified knowledge base with BM25 + vectors.",
    what: "Guardian searches only its verified knowledge base — no open web and no guessing.",
    accent: "#c084fc",
    icon: Database,
  },
  {
    id: "router",
    step: "04",
    title: "Pick the AI model",
    desc: "Groq first, then Gemini, then rule fallback.",
    what: "Groq answers first; if it fails or hits quota, Gemini is tried next, then deterministic rules.",
    accent: "#4ade80",
    icon: GitBranch,
  },
  {
    id: "trust",
    step: "05",
    title: "Check the facts",
    desc: "Phone numbers and URLs verified against sources.",
    what: "Every phone number and URL in the draft is checked against the verified knowledge base.",
    accent: "#fbbf24",
    icon: ShieldCheck,
  },
  {
    id: "action",
    step: "06",
    title: "Safe answer out",
    desc: "Briefings, action plans or DRAFT-ONLY case files.",
    what: "The result is advisory — briefings, action plans or a DRAFT-ONLY case file — and is never auto-filed.",
    accent: "#fb7185",
    icon: FileText,
  },
];

function providerColor(provider?: string | null): string {
  const value = (provider ?? "").toLowerCase();
  if (value.includes("groq")) return "#4ade80";
  if (value.includes("gemini")) return "#60a5fa";
  if (value.includes("rule") || value.includes("determin")) return "#fbbf24";
  return "#5eead4";
}

function providerName(provider?: string | null): string {
  const value = (provider ?? "").toLowerCase();
  if (value.includes("groq")) return "Groq";
  if (value.includes("gemini")) return "Gemini";
  if (value.includes("rule") || value.includes("determin")) return "Rules";
  return humanize(provider);
}

function Connector({
  color,
  delay,
  paused,
}: {
  color: string;
  delay: number;
  paused: boolean;
}) {
  return (
    <div className="relative flex w-7 shrink-0 items-center 2xl:w-9" aria-hidden="true">
      <span className="absolute inset-x-0 top-1/2 h-[2px] -translate-y-1/2 rounded-full bg-white/[0.09]" />
      <span
        className={classNames(
          "absolute top-1/2 h-1.5 w-1.5 rounded-full",
          !paused && "ai-travel"
        )}
        style={{
          left: "30%",
          backgroundColor: color,
          boxShadow: `0 0 10px ${color}`,
          animationDelay: `${delay}s`,
          opacity: paused ? 0.7 : undefined,
        }}
      />
      <ChevronRight
        className="absolute right-0 top-1/2 h-3.5 w-3.5 -translate-y-1/2"
        style={{ color, opacity: 0.7 }}
      />
    </div>
  );
}

function StageCard({
  stage,
  selected,
  metric,
  onSelect,
}: {
  stage: Stage;
  selected: boolean;
  metric: string;
  onSelect: (id: StageId) => void;
}) {
  const Icon = stage.icon;
  const accent = stage.accent;

  return (
    <button
      type="button"
      onClick={() => onSelect(stage.id)}
      aria-pressed={selected}
      className={classNames(
        "group relative flex min-w-0 flex-1 flex-col rounded-2xl border p-3 text-left transition-all duration-300 focus-visible:outline-none focus-visible:ring-2 focus-visible:ring-emerald-300/60 focus-visible:ring-offset-2 focus-visible:ring-offset-[#050d09] sm:p-3.5",
        selected
          ? ""
          : "border-white/[0.08] bg-[#0a1913]/80 hover:border-white/[0.16] hover:bg-[#0d2018]/90"
      )}
      style={
        selected
          ? {
              borderColor: `${accent}99`,
              backgroundColor: `${accent}17`,
              boxShadow: `0 22px 55px -26px ${accent}, inset 0 1px 0 rgba(255,255,255,0.10)`,
              transform: "translateY(-3px)",
            }
          : { boxShadow: "0 16px 40px -30px rgba(0,0,0,0.9)" }
      }
    >
      <span
        aria-hidden="true"
        className="pointer-events-none absolute -bottom-4 left-1/2 h-3 w-2/3 -translate-x-1/2 rounded-full blur-md transition-opacity"
        style={{ backgroundColor: `${accent}30`, opacity: selected ? 1 : 0.45 }}
      />
      <div className="flex items-center justify-between gap-2">
        <span
          className="font-mono text-[9px] font-semibold tracking-[0.18em]"
          style={{ color: accent }}
        >
          STEP {stage.step}
        </span>
        <span
          className="grid h-7 w-7 shrink-0 place-items-center rounded-lg border"
          style={{
            backgroundColor: `${accent}1c`,
            borderColor: `${accent}40`,
            color: accent,
          }}
        >
          <Icon className="h-3.5 w-3.5" />
        </span>
      </div>
      <h3 className="mt-2.5 text-[13px] font-semibold leading-tight text-white">
        {stage.title}
      </h3>
      <p className="mt-1 hidden text-[11px] leading-[1.45] text-emerald-50/55 sm:block">
        {stage.desc}
      </p>
      <span
        className="mt-auto inline-flex items-center gap-1.5 pt-2 text-[10px] font-medium leading-tight"
        style={{ color: accent }}
        title={metric}
      >
        <span
          className="h-1.5 w-1.5 shrink-0 rounded-full"
          style={{ backgroundColor: accent, boxShadow: `0 0 8px ${accent}` }}
        />
        <span className="truncate">{metric}</span>
      </span>
    </button>
  );
}

type ChipTone = "default" | "raw" | "good" | "warn" | "bad";

const CHIP_TONES: Record<ChipTone, string> = {
  default: "border-white/[0.09] bg-white/[0.05] text-white/75",
  raw: "border-rose-300/25 bg-rose-400/10 text-rose-100/85",
  good: "border-emerald-300/25 bg-emerald-400/10 text-emerald-100",
  warn: "border-amber-300/25 bg-amber-400/10 text-amber-100",
  bad: "border-rose-300/30 bg-rose-400/15 text-rose-100",
};

function ExampleChip({
  children,
  tone = "default",
  accent,
  icon: Icon,
}: {
  children: React.ReactNode;
  tone?: ChipTone;
  accent?: string;
  icon?: LucideIcon;
}) {
  return (
    <span
      className={classNames(
        "inline-flex h-6 max-w-full items-center gap-1.5 rounded-md border px-2 text-[10px] font-medium leading-none",
        CHIP_TONES[tone]
      )}
      style={
        accent
          ? {
              borderColor: `${accent}55`,
              backgroundColor: `${accent}17`,
              color: accent,
            }
          : undefined
      }
    >
      {Icon && <Icon className="h-3 w-3 shrink-0" />}
      <span className="truncate">{children}</span>
    </span>
  );
}

function ProviderChip({ provider }: { provider: ProviderInfo }) {
  const blocked = provider.ready === false;
  return (
    <span
      className="inline-flex h-6 items-center gap-1.5 rounded-md border px-2 text-[10px] font-medium leading-none"
      title={`${provider.label} · ${provider.detail}${
        blocked ? " · no key" : ""
      } · ${compactNumber(provider.calls)} calls`}
      style={{
        borderColor: blocked ? "rgba(251, 113, 133, 0.3)" : `${provider.color}44`,
        backgroundColor: blocked ? "rgba(251, 113, 133, 0.08)" : `${provider.color}12`,
        color: blocked ? "rgba(230, 242, 234, 0.45)" : provider.color,
      }}
    >
      <span
        className={classNames(
          "h-1.5 w-1.5 rounded-full",
          provider.ready !== false && "ai-led"
        )}
        style={{
          backgroundColor: blocked ? "#fb7185" : provider.color,
          boxShadow: blocked ? undefined : `0 0 8px ${provider.color}`,
          opacity: provider.ready === null ? 0.5 : 1,
        }}
      />
      {provider.label}
      {blocked ? (
        <span className="text-[8px] uppercase tracking-wide text-rose-200/80">no key</span>
      ) : (
        <span className="tabular-nums text-white/40">{compactNumber(provider.calls)}</span>
      )}
    </span>
  );
}

function StageExample({
  stage,
  activeSources,
  totalSources,
  providers,
  stats,
}: {
  stage: Stage;
  activeSources: number;
  totalSources: number;
  providers: ProviderInfo[];
  stats: AIMonitoring["ai_stats"] | undefined;
}) {
  const accent = stage.accent;
  let input: React.ReactNode;
  let output: React.ReactNode;

  switch (stage.id) {
    case "signals":
      input = (
        <>
          <ExampleChip icon={Activity}>Guard alert</ExampleChip>
          <ExampleChip icon={FileText}>Case update</ExampleChip>
          <ExampleChip icon={Bot}>Admin or autopilot ask</ExampleChip>
        </>
      );
      output = (
        <>
          <ExampleChip accent={accent} icon={Sparkles}>
            Request enters the pipeline
          </ExampleChip>
          {stats && (
            <ExampleChip tone="good">{compactNumber(stats.total_requests)} handled</ExampleChip>
          )}
        </>
      );
      break;

    case "context":
      input = <ExampleChip tone="raw">Raw IMEI, phone and exact GPS</ExampleChip>;
      output = (
        <>
          <ExampleChip tone="good" icon={LockKeyhole}>
            IMEI •••• 4821
          </ExampleChip>
          <ExampleChip tone="good" icon={LockKeyhole}>
            Phone •••• 88
          </ExampleChip>
          <ExampleChip tone="good" icon={LockKeyhole}>
            GPS ~1 km
          </ExampleChip>
        </>
      );
      break;

    case "rag":
      input = <ExampleChip>Question: “phone snatched — what now?”</ExampleChip>;
      output = (
        <>
          <ExampleChip tone="good" icon={Database}>
            {totalSources > 0
              ? `${activeSources}/${totalSources} verified docs`
              : "Verified docs only"}
          </ExampleChip>
          <ExampleChip>Keyword match</ExampleChip>
          <ExampleChip>Vector match</ExampleChip>
          <ExampleChip>Merged best results</ExampleChip>
        </>
      );
      break;

    case "router":
      input = <ExampleChip>Redacted prompt + retrieved sources</ExampleChip>;
      output = (
        <>
          {providers.map((provider, index) => (
            <span key={provider.key} className="inline-flex items-center gap-1">
              <ProviderChip provider={provider} />
              {index < providers.length - 1 && (
                <ChevronRight className="h-3 w-3 text-white/25" />
              )}
            </span>
          ))}
          {stats && <ExampleChip>{stats.avg_latency_ms} ms avg</ExampleChip>}
        </>
      );
      break;

    case "trust":
      input = <ExampleChip>Draft answer with phone numbers and URLs</ExampleChip>;
      output = (
        <>
          <ExampleChip tone="good" icon={CheckCircle2}>
            999 verified
          </ExampleChip>
          <ExampleChip tone="good" icon={CheckCircle2}>
            gd.police.gov.bd verified
          </ExampleChip>
          <ExampleChip tone="bad" icon={ShieldAlert}>
            unknown link flagged
          </ExampleChip>
        </>
      );
      break;

    default:
      input = <ExampleChip>Verified, grounded answer</ExampleChip>;
      output = (
        <>
          <ExampleChip tone="warn" icon={FileText}>
            DRAFT ONLY
          </ExampleChip>
          <ExampleChip tone="good" icon={ShieldCheck}>
            Audit logged
          </ExampleChip>
          <ExampleChip>Human reviews</ExampleChip>
        </>
      );
      break;
  }

  return (
    <div className="mt-2.5 flex flex-wrap items-center gap-2">
      <div className="flex min-w-0 max-w-full flex-wrap items-center gap-1.5 rounded-xl border border-white/[0.06] bg-black/25 px-2 py-1.5">
        <span className="mr-0.5 text-[9px] font-semibold uppercase tracking-[0.18em] text-emerald-50/35">
          In
        </span>
        {input}
      </div>
      <ArrowRight className="h-4 w-4 shrink-0 text-emerald-50/30" />
      <div className="flex min-w-0 max-w-full flex-wrap items-center gap-1.5 rounded-xl border border-white/[0.06] bg-black/25 px-2 py-1.5">
        <span className="mr-0.5 text-[9px] font-semibold uppercase tracking-[0.18em] text-emerald-50/35">
          Out
        </span>
        {output}
      </div>
    </div>
  );
}

function StageSpotlight({
  stage,
  activeSources,
  totalSources,
  providers,
  stats,
}: {
  stage: Stage;
  activeSources: number;
  totalSources: number;
  providers: ProviderInfo[];
  stats: AIMonitoring["ai_stats"] | undefined;
}) {
  const Icon = stage.icon;
  const accent = stage.accent;

  return (
    <div className="ai-glass flex min-w-0 flex-col rounded-2xl p-3.5 md:p-4">
      <div className="flex items-start gap-3">
        <span
          className="grid h-10 w-10 shrink-0 place-items-center rounded-xl border"
          style={{
            backgroundColor: `${accent}1c`,
            borderColor: `${accent}59`,
            color: accent,
            boxShadow: `0 0 26px -10px ${accent}`,
          }}
        >
          <Icon className="h-4 w-4" />
        </span>
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
            <span
              className="rounded-full border px-2 py-0.5 font-mono text-[9px] font-semibold tracking-[0.14em]"
              style={{
                borderColor: `${accent}4d`,
                backgroundColor: `${accent}14`,
                color: accent,
              }}
            >
              STEP {stage.step} OF 06
            </span>
            <h3 className="text-sm font-semibold text-white md:text-[15px]">
              {stage.title}
            </h3>
          </div>
          <p className="mt-1 max-w-3xl text-[12.5px] leading-5 text-emerald-50/70">
            {stage.what}
          </p>
        </div>
      </div>
      <StageExample
        stage={stage}
        activeSources={activeSources}
        totalSources={totalSources}
        providers={providers}
        stats={stats}
      />
    </div>
  );
}

function PodLink({ label, onClick }: { label: string; onClick: () => void }) {
  return (
    <button
      type="button"
      onClick={onClick}
      title={label}
      aria-label={label}
      className="grid h-6 w-6 shrink-0 place-items-center rounded-md border border-white/[0.08] bg-white/[0.04] text-emerald-50/60 transition hover:border-emerald-300/30 hover:bg-emerald-400/10 hover:text-emerald-100"
    >
      <ArrowUpRight className="h-3 w-3" />
    </button>
  );
}

function LiveTrail({
  interactions,
  autopilotStatus,
  paused,
  onNavigate,
}: {
  interactions: AIInteraction[];
  autopilotStatus: AutopilotStatus | null;
  paused: boolean;
  onNavigate: (tab: TabId) => void;
}) {
  const usage = autopilotStatus?.usage;
  const armed = autopilotStatus?.armed ?? false;
  const pct =
    usage && usage.calls_cap > 0
      ? Math.min(100, Math.round((usage.calls_today / usage.calls_cap) * 100))
      : 0;

  return (
    <aside className="ai-glass hidden min-w-0 flex-col rounded-2xl p-3.5 xl:flex">
      <div className="flex items-center justify-between gap-2">
        <div className="flex items-center gap-2">
          <span
            className={classNames(
              "h-1.5 w-1.5 rounded-full bg-emerald-300",
              !paused && "ai-led"
            )}
          />
          <h3 className="text-[10px] font-semibold uppercase tracking-[0.14em] text-white/80">
            Latest live requests
          </h3>
        </div>
        <PodLink label="Open AI health" onClick={() => onNavigate("monitoring")} />
      </div>

      <div className="mt-2 flex flex-1 flex-col gap-1.5">
        {interactions.length === 0 ? (
          <div className="flex flex-1 flex-col items-center justify-center gap-1 rounded-lg border border-dashed border-white/[0.08] px-3 py-4 text-center">
            <Sparkles className="h-4 w-4 text-emerald-300/50" />
            <p className="text-[10px] leading-4 text-emerald-50/45">
              No AI requests yet — new calls will appear here live.
            </p>
          </div>
        ) : (
          interactions.slice(0, 3).map((item) => {
            const ok = item.status === "success";
            const color = ok ? providerColor(item.provider) : "#fb7185";
            const totalTokens = item.prompt_tokens + item.completion_tokens;
            return (
              <div
                key={item.id}
                title={`${humanize(item.feature)} · ${item.provider}/${item.model_name} · ${
                  item.latency_ms
                } ms · ${compactNumber(totalTokens)} tokens · ${humanize(item.status)} · ${relativeTime(
                  item.created_at
                )}`}
                className="rounded-lg border border-white/[0.06] bg-white/[0.035] px-2.5 py-1.5"
              >
                <div className="flex items-center gap-2">
                  <span
                    className="h-1.5 w-1.5 shrink-0 rounded-full"
                    style={{ backgroundColor: color, boxShadow: `0 0 8px ${color}` }}
                  />
                  <span className="min-w-0 flex-1 truncate text-[11px] font-medium text-white/85">
                    {humanize(item.feature)}
                  </span>
                  {item.used_fallback && (
                    <span className="shrink-0 rounded border border-amber-300/25 bg-amber-400/10 px-1 py-px text-[8px] font-semibold uppercase tracking-wide text-amber-200">
                      fallback
                    </span>
                  )}
                  <span className="shrink-0 font-mono text-[10px] tabular-nums text-emerald-50/70">
                    {item.latency_ms} ms
                  </span>
                </div>
                <div className="mt-1 flex items-center justify-between gap-2 text-[9.5px] text-emerald-50/40">
                  <span className="truncate" style={{ color: ok ? color : undefined }}>
                    {providerName(item.provider)} · {item.model_name}
                  </span>
                  <span className="shrink-0 tabular-nums">
                    {compactNumber(totalTokens)} tok · {relativeTime(item.created_at)}
                  </span>
                </div>
              </div>
            );
          })
        )}
      </div>

      <div className="mt-2.5 flex items-center gap-2 border-t border-white/[0.07] pt-2.5">
        <Bot className="h-3.5 w-3.5 shrink-0 text-emerald-300" />
        <div className="min-w-0 flex-1">
          <div className="flex items-center justify-between gap-2 text-[10px]">
            <span className="truncate font-medium text-white/75">
              Autopilot{" "}
              <span className={armed ? "text-emerald-300" : "text-emerald-50/40"}>
                · {autopilotStatus ? (armed ? "on duty" : "standby") : "offline"}
              </span>
            </span>
            <span className="shrink-0 tabular-nums text-emerald-50/45">
              {usage
                ? `${compactNumber(usage.calls_today)}/${compactNumber(usage.calls_cap)} calls`
                : "no budget data"}
            </span>
          </div>
          <div className="mt-1 h-1 overflow-hidden rounded-full bg-white/[0.08]">
            <div
              className="h-full rounded-full transition-[width] duration-700"
              style={{
                width: `${pct}%`,
                backgroundColor: armed ? "#4ade80" : "#60a5fa",
                boxShadow: armed ? "0 0 8px rgba(74, 222, 128, 0.4)" : undefined,
              }}
            />
          </div>
        </div>
        <PodLink label="Open AI autopilot" onClick={() => onNavigate("automation")} />
      </div>
    </aside>
  );
}

export default function AiPipelineWorkspace({
  monitoring,
  autopilotStatus,
  knowledge,
  onRefresh,
  onNavigate,
}: {
  monitoring: AIMonitoring | null;
  autopilotStatus: AutopilotStatus | null;
  knowledge: KnowledgeDoc[];
  onRefresh: () => Promise<void>;
  onNavigate: (tab: TabId) => void;
}) {
  const [paused, setPaused] = useState(false);
  const [auto, setAuto] = useState(true);
  const [selectedId, setSelectedId] = useState<StageId>("signals");
  const [refreshing, setRefreshing] = useState(false);
  const [frameH, setFrameH] = useState<number | null>(null);
  const rootRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
      setPaused(true);
      setAuto(false);
    }
  }, []);

  useEffect(() => {
    const measure = () => {
      const element = rootRef.current;
      if (!element) return;
      const rect = element.getBoundingClientRect();
      const top = rect.top + window.scrollY;
      const main = element.closest("main");
      const padBottom = main
        ? parseFloat(window.getComputedStyle(main).paddingBottom) || 0
        : 0;
      setFrameH(Math.max(360, Math.floor(window.innerHeight - top - padBottom)));
    };
    measure();
    const observer = new ResizeObserver(measure);
    observer.observe(document.documentElement);
    const header = document.querySelector("header");
    if (header) observer.observe(header);
    window.addEventListener("resize", measure);
    return () => {
      observer.disconnect();
      window.removeEventListener("resize", measure);
    };
  }, []);

  useEffect(() => {
    if (paused || !auto) return;
    const timer = window.setInterval(() => {
      setSelectedId((current) => {
        const index = STAGES.findIndex((stage) => stage.id === current);
        return STAGES[(index + 1) % STAGES.length]?.id ?? "signals";
      });
    }, 5600);
    return () => window.clearInterval(timer);
  }, [paused, auto]);

  const llm = monitoring?.llm_config;
  const stats = monitoring?.ai_stats;
  const interactions = monitoring?.recent_interactions ?? [];
  const latestHop = interactions[0];
  const activeSources = useMemo(
    () => knowledge.filter((doc) => doc.is_active).length,
    [knowledge]
  );
  const fallbackRate =
    stats && stats.total_requests > 0
      ? Math.round((stats.fallback_requests / stats.total_requests) * 100)
      : 0;
  const groqCalls = monitoring?.provider_breakdown?.groq ?? 0;
  const geminiCalls = monitoring?.provider_breakdown?.gemini ?? 0;
  const ruleCalls = monitoring?.provider_breakdown?.deterministic_fallback ?? 0;

  const activeIndex = Math.max(
    0,
    STAGES.findIndex((stage) => stage.id === selectedId)
  );
  const activeStage = STAGES[activeIndex] ?? STAGES[0];

  const providers: ProviderInfo[] = [
    {
      key: "groq",
      label: "Groq",
      color: "#4ade80",
      ready: llm ? llm.groq_configured : null,
      calls: groqCalls,
      detail: llm?.groq_model || "openai/gpt-oss-120b",
    },
    {
      key: "gemini",
      label: "Gemini",
      color: "#60a5fa",
      ready: llm ? llm.gemini_configured : null,
      calls: geminiCalls,
      detail: llm?.gemini_model || "gemini-3.5-flash-lite",
    },
    {
      key: "rules",
      label: "Rules",
      color: "#fbbf24",
      ready: true,
      calls: ruleCalls,
      detail: "rule-grounded-v1 · deterministic",
    },
  ];

  const kpis = [
    { label: "Requests", value: stats ? compactNumber(stats.total_requests) : "—" },
    { label: "Fallback", value: stats ? `${fallbackRate}%` : "—" },
    { label: "Latency", value: stats ? `${stats.avg_latency_ms} ms` : "—" },
    {
      label: "Verified docs",
      value: knowledge.length > 0 ? `${activeSources}/${knowledge.length}` : "—",
    },
  ];

  const stageMetrics: Record<StageId, string> = {
    signals: stats ? `${compactNumber(stats.total_requests)} handled` : "Listening for events",
    context: "Masked before any AI",
    rag:
      knowledge.length > 0
        ? `${activeSources}/${knowledge.length} docs active`
        : "Verified docs only",
    router: stats
      ? `${stats.avg_latency_ms} ms avg · ${fallbackRate}% fallback`
      : "Groq → Gemini → rules",
    trust: "999 & gov URLs checked",
    action: "Draft only · audited",
  };

  const selectStage = (id: StageId) => {
    setAuto(false);
    setSelectedId(id);
  };

  const handleRefresh = async () => {
    if (refreshing) return;
    setRefreshing(true);
    try {
      await onRefresh();
    } finally {
      setRefreshing(false);
    }
  };

  return (
    <div
      ref={rootRef}
      className="relative isolate h-[calc(100dvh-112px)] w-full overflow-hidden rounded-2xl border border-white/[0.07] text-[#e6f2ea]"
      style={{ height: frameH ? `${frameH}px` : undefined, background: "#050d09" }}
    >
      <div
        aria-hidden
        className="pointer-events-none absolute inset-0"
        style={{
          background:
            "radial-gradient(120% 95% at 50% 0%, #0f241a 0%, #081511 44%, #040b08 100%)",
        }}
      />
      <div
        aria-hidden
        className="pointer-events-none absolute inset-0"
        style={{
          background:
            "radial-gradient(55% 50% at 50% 42%, rgba(52, 211, 153, 0.16), transparent 72%)",
        }}
      />
      <div aria-hidden className="ai-grid-floor" />
      <div
        aria-hidden
        className="pointer-events-none absolute -left-24 top-8 h-72 w-72 rounded-full bg-[#34d399]/[0.14] blur-[90px]"
      />
      <div
        aria-hidden
        className="pointer-events-none absolute -right-20 top-1/3 h-80 w-80 rounded-full bg-[#60a5fa]/[0.10] blur-[100px]"
      />
      <div
        aria-hidden
        className="pointer-events-none absolute inset-0"
        style={{
          background:
            "radial-gradient(ellipse at center, transparent 42%, rgba(2, 7, 5, 0.75) 100%)",
        }}
      />

      <div className="relative z-10 flex h-full flex-col">
        <header className="flex shrink-0 flex-wrap items-center justify-between gap-x-3 gap-y-2 px-4 pb-1 pt-3.5 md:px-5">
          <div className="flex min-w-0 items-center gap-2.5">
            <span className="grid h-9 w-9 shrink-0 place-items-center rounded-xl border border-emerald-300/20 bg-emerald-400/10 text-emerald-300 shadow-[0_0_24px_-6px_rgba(52,211,153,0.6)]">
              <Sparkles className="h-4 w-4" />
            </span>
            <div className="min-w-0">
              <div className="flex items-center gap-2">
                <h2 className="truncate text-sm font-semibold tracking-tight text-white md:text-[15px]">
                  AI pipeline
                </h2>
                <span className="inline-flex items-center gap-1 rounded-full border border-emerald-300/25 bg-emerald-400/10 px-2 py-0.5 text-[9px] font-semibold uppercase tracking-[0.16em] text-emerald-200">
                  <span
                    className={classNames(
                      "h-1.5 w-1.5 rounded-full bg-emerald-300",
                      !paused && "ai-led"
                    )}
                  />
                  Live
                </span>
              </div>
              <p className="hidden truncate text-[11px] leading-tight text-emerald-50/45 sm:block">
                Follow a live request from alert to safe answer.
              </p>
            </div>
          </div>

          <div className="hidden items-center gap-3 rounded-full border border-white/[0.08] bg-black/30 px-3.5 py-1.5 backdrop-blur-md xl:flex">
            {kpis.map((kpi) => (
              <span
                key={kpi.label}
                className="flex items-baseline gap-1.5"
                title={`${kpi.label}: ${kpi.value}`}
              >
                <span className="text-[9px] font-semibold uppercase tracking-[0.14em] text-emerald-50/40">
                  {kpi.label}
                </span>
                <span className="text-[11px] font-semibold tabular-nums text-white/90">
                  {kpi.value}
                </span>
              </span>
            ))}
          </div>

          <div className="flex items-center gap-1.5">
            <div className="hidden items-center gap-2.5 rounded-full border border-white/[0.08] bg-black/30 px-3 py-1.5 backdrop-blur-md xl:flex">
              {providers.map((provider) => (
                <span
                  key={provider.key}
                  className="inline-flex items-center gap-1.5 text-[10px]"
                  title={`${provider.label} · ${provider.detail}${
                    provider.ready === false ? " · no key" : ""
                  } · ${compactNumber(provider.calls)} calls`}
                >
                  <span
                    className={classNames(
                      "h-1.5 w-1.5 rounded-full",
                      provider.ready !== false && !paused && "ai-led"
                    )}
                    style={{
                      backgroundColor:
                        provider.ready === false ? "#fb7185" : provider.color,
                      boxShadow:
                        provider.ready === false
                          ? undefined
                          : `0 0 8px ${provider.color}`,
                      opacity: provider.ready === null ? 0.5 : 1,
                    }}
                  />
                  <span
                    className="font-semibold"
                    style={{
                      color:
                        provider.ready === false
                          ? "rgba(230, 242, 234, 0.45)"
                          : provider.color,
                    }}
                  >
                    {provider.label}
                  </span>
                  <span className="tabular-nums text-emerald-50/45">
                    {compactNumber(provider.calls)}
                  </span>
                </span>
              ))}
            </div>
            <button
              type="button"
              onClick={() => setPaused((current) => !current)}
              aria-pressed={paused}
              aria-label={paused ? "Resume animation" : "Pause animation"}
              title={paused ? "Resume animation" : "Pause animation"}
              className="grid h-8 w-8 place-items-center rounded-lg border border-white/10 bg-black/35 text-emerald-50/80 backdrop-blur-md transition hover:border-emerald-300/30 hover:bg-emerald-400/10 hover:text-emerald-100"
            >
              {paused ? (
                <Play className="h-3.5 w-3.5" />
              ) : (
                <Pause className="h-3.5 w-3.5" />
              )}
            </button>
            <button
              type="button"
              onClick={() => void handleRefresh()}
              disabled={refreshing}
              aria-label="Refresh live data"
              title="Refresh live data"
              className="grid h-8 w-8 place-items-center rounded-lg border border-white/10 bg-black/35 text-emerald-50/80 backdrop-blur-md transition hover:border-emerald-300/30 hover:bg-emerald-400/10 hover:text-emerald-100 disabled:opacity-60"
            >
              <RefreshCw
                className={classNames("h-3.5 w-3.5", refreshing && "animate-spin")}
              />
            </button>
          </div>
        </header>

        <section className="relative flex min-h-0 flex-1 flex-col justify-center overflow-hidden px-4 py-2 md:px-5">
          <div className="mb-3 flex items-center justify-between gap-3">
            <p className="inline-flex min-w-0 items-center gap-1.5 text-[10.5px] text-emerald-50/50">
              <MousePointerClick className="h-3.5 w-3.5 shrink-0" />
              <span className="truncate">
                Click any step to see what happens.
                <span className="hidden xl:inline">
                  {" "}
                  Glowing dots show live requests moving left → right.
                </span>
              </span>
            </p>
            {latestHop && (
              <span className="hidden shrink-0 items-center gap-1.5 rounded-full border border-white/[0.08] bg-black/25 px-2.5 py-1 text-[10px] text-emerald-50/60 lg:inline-flex xl:hidden">
                <span
                  className="h-1.5 w-1.5 rounded-full"
                  style={{
                    backgroundColor: providerColor(latestHop.provider),
                    boxShadow: `0 0 8px ${providerColor(latestHop.provider)}`,
                  }}
                />
                Latest: {humanize(latestHop.feature)} ·{" "}
                {providerName(latestHop.provider)} · {latestHop.latency_ms} ms
              </span>
            )}
          </div>

          <div className="grid grid-cols-2 gap-2 sm:grid-cols-3 sm:gap-2.5 xl:hidden">
            {STAGES.map((stage) => (
              <StageCard
                key={stage.id}
                stage={stage}
                selected={stage.id === activeStage.id}
                metric={stageMetrics[stage.id]}
                onSelect={selectStage}
              />
            ))}
          </div>

          <div className="hidden xl:flex xl:items-stretch">
            {STAGES.map((stage, index) => (
              <React.Fragment key={stage.id}>
                <StageCard
                  stage={stage}
                  selected={stage.id === activeStage.id}
                  metric={stageMetrics[stage.id]}
                  onSelect={selectStage}
                />
                {index < STAGES.length - 1 && (
                  <Connector
                    color={STAGES[index + 1].accent}
                    delay={index * 0.28}
                    paused={paused}
                  />
                )}
              </React.Fragment>
            ))}
          </div>
        </section>

        <section className="grid shrink-0 grid-cols-1 gap-3 px-4 pb-3.5 pt-1 md:px-5 xl:grid-cols-[minmax(0,1fr)_300px] 2xl:grid-cols-[minmax(0,1fr)_330px]">
          <StageSpotlight
            stage={activeStage}
            activeSources={activeSources}
            totalSources={knowledge.length}
            providers={providers}
            stats={stats}
          />
          <LiveTrail
            interactions={interactions}
            autopilotStatus={autopilotStatus}
            paused={paused}
            onNavigate={onNavigate}
          />
        </section>
      </div>
    </div>
  );
}
