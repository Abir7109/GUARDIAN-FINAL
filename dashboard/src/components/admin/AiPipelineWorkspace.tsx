"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import {
  Activity,
  ArrowUpRight,
  Bot,
  CheckCircle2,
  CircleDot,
  Cpu,
  Database,
  FileText,
  Gauge,
  GitBranch,
  LockKeyhole,
  MousePointerClick,
  Pause,
  Play,
  RefreshCw,
  ScanSearch,
  ShieldCheck,
  Sparkles,
  Waypoints,
  type LucideIcon,
} from "lucide-react";
import type { AIMonitoring, AutopilotStatus, KnowledgeDoc } from "@/lib/api";
import {
  classNames,
  compactNumber,
  formatDuration,
  humanize,
  relativeTime,
  severityTone,
} from "@/lib/admin-ui";
import type { TabId } from "@/lib/navigation";
import { Badge, PageHeader, SectionHeading, StatCard } from "@/components/admin/ui";

type Stage = {
  id: string;
  step: string;
  title: string;
  line1: string;
  line2: string;
  tagline: string;
  summary: string;
  bullets: string[];
  code: string;
  icon: LucideIcon;
};

const STAGES: Stage[] = [
  {
    id: "signals",
    step: "01 · INPUT",
    title: "Signals in",
    line1: "Guard events · incident",
    line2: "Admin or autopilot ask",
    tagline: "Where every request starts",
    summary:
      "Everything begins with a concrete signal: a Guard event from the phone, a synced incident report, or an admin or autopilot request such as a briefing, dossier or triage.",
    bullets: [
      "The Android app records incidents offline first and syncs through a durable outbox.",
      "Guard telemetry, events and consent-based locations arrive through the /guard routes.",
      "Admin and Autopilot requests enter through /api/v1/ai and /api/v1/admin.",
    ],
    code: "backend/app/api/v1/ai.py · backend/app/api/v1/guard.py",
    icon: Activity,
  },
  {
    id: "context",
    step: "02 · PRIVACY",
    title: "Redact & context",
    line1: "Mask IMEI · phone · GPS",
    line2: "Timeline + rule trace",
    tagline: "Assemble context, mask sensitive data",
    summary:
      "Guardian collects the incident record, timeline, checklist, Guard signals and retrieved knowledge, then redacts sensitive identifiers before any external model sees the prompt.",
    bullets: [
      "IMEIs, BD phone numbers and exact lat/lng decimals are masked by redact_sensitive_fields().",
      "Sensitive incident payloads are never routed to the secondary provider unless explicitly allowed.",
      "The deterministic rule trace records what is observed versus what is still missing.",
    ],
    code: "backend/app/ai/provider.py · redact_sensitive_fields",
    icon: ScanSearch,
  },
  {
    id: "rag",
    step: "03 · GROUNDING",
    title: "Hybrid RAG",
    line1: "BM25 + hashed vectors",
    line2: "RRF over verified KB",
    tagline: "Retrieve only from verified sources",
    summary:
      "Retrieval runs exclusively over the verified knowledge base: bilingual query expansion, BM25 keyword ranking and 128-dimension hashed dense vectors fused with reciprocal-rank fusion.",
    bullets: [
      "Bangla and Banglish terms expand into operator, MFS, GD and IMEI synonyms.",
      "A strict grounding threshold rejects weak matches instead of guessing.",
      "Citations keep the publisher, source URL and last-verified date attached.",
    ],
    code: "backend/app/rag/pipeline.py · HybridRAGPipeline",
    icon: Database,
  },
  {
    id: "router",
    step: "04 · ROUTING",
    title: "LLM router",
    line1: "Groq → Gemini → rules",
    line2: "Retry · cooldown · log",
    tagline: "Groq first, Gemini second, rules always",
    summary:
      "A provider-independent router sends each prompt to Groq first, falls back to Gemini, and finally to a deterministic rule-grounded response, so answers survive missing keys, quota limits and provider outages.",
    bullets: [
      "Transient errors retry once; HTTP 429 honors Retry-After and cools the provider down.",
      "Invalid model or key failures fall back immediately without retrying.",
      "Each call records provider, model, tokens, latency and the fallback flag.",
    ],
    code: "backend/app/ai/provider.py · LLMRouter.generate",
    icon: GitBranch,
  },
  {
    id: "trust",
    step: "05 · VERIFY",
    title: "Trust layer",
    line1: "Checks numbers & URLs",
    line2: "Verified vs unsupported",
    tagline: "Check every number and URL before advice ships",
    summary:
      "Before an answer becomes guidance, the Trust Layer extracts phone numbers and URLs and matches them against the verified knowledge base.",
    bullets: [
      "Recognised sources such as 999 or gd.police.gov.bd are labelled verified.",
      "Fabricated helplines and lookalike URLs are flagged unsupported and never silently followed.",
      "The safety prompt forbids invented facts, suspect accusations, and claims that Guardian files a GD.",
    ],
    code: "backend/app/ai/trust.py · ClaimVerifier",
    icon: ShieldCheck,
  },
  {
    id: "action",
    step: "06 · OUTPUT",
    title: "Safe action",
    line1: "Dossier · draft GD",
    line2: "Audited, never auto-filed",
    tagline: "Advisory output, audited end to end",
    summary:
      "Outputs stay labelled and advisory: readiness scores, prioritised action plans, DRAFT-ONLY case files and audited automation. Emergencies reach admins, never an official filing.",
    bullets: [
      "Case files are always watermarked DRAFT ONLY and are never filed, signed or sent automatically.",
      "Autopilot may notify admins, queue a check-in, draft a GD or gate an emergency-contact SMS.",
      "Every AI interaction, operator command and admin action is written to the audit trail.",
    ],
    code: "backend/app/services/autopilot.py · backend/app/services/case_file.py",
    icon: FileText,
  },
];

const GUARDRAILS: Array<{ title: string; detail: string; icon: LucideIcon }> = [
  {
    title: "Grounded or silent",
    detail:
      "Answers come only from verified sources above a strict retrieval threshold; weak matches are refused instead of improvised.",
    icon: Database,
  },
  {
    title: "No invented facts or accusations",
    detail:
      "The system prompt forbids fabricated dates, locations, IMEIs, helplines and URLs, and the Trust Layer flags unsupported numbers and links.",
    icon: ShieldCheck,
  },
  {
    title: "Draft only, human decides",
    detail:
      "Case files stay watermarked DRAFT ONLY. Nothing is filed, signed or sent to an authority automatically, and AI never identifies a suspect.",
    icon: FileText,
  },
  {
    title: "Privacy before providers",
    detail:
      "IMEIs, BD phone numbers and precise coordinates are redacted before external calls; sensitive payloads are not sent to a secondary provider.",
    icon: LockKeyhole,
  },
  {
    title: "Budget-capped autonomy",
    detail:
      "Free-tier daily token and call budgets, a 90-second minimum interval, an hourly action cap and a per-device cooldown bound every autopilot decision.",
    icon: Gauge,
  },
  {
    title: "Everything is audited",
    detail:
      "Every AI call, Guard command and admin action records actor, reason, provider, tokens and latency in the audit trail.",
    icon: CheckCircle2,
  },
];

function usePausableSvg(paused: boolean) {
  const ref = useRef<SVGSVGElement | null>(null);
  useEffect(() => {
    const svg = ref.current;
    if (!svg) return;
    if (paused) svg.pauseAnimations();
    else svg.unpauseAnimations();
  }, [paused]);
  return ref;
}

function SvgCard({
  x,
  y,
  w,
  h,
  step,
  title,
  lines = [],
  accent = "var(--brand)",
  selected = false,
  interactive = false,
  onSelect,
  tooltip,
  badge,
}: {
  x: number;
  y: number;
  w: number;
  h: number;
  step?: string;
  title: string;
  lines?: string[];
  accent?: string;
  selected?: boolean;
  interactive?: boolean;
  onSelect?: () => void;
  tooltip?: string;
  badge?: string;
}) {
  return (
    <g
      className={interactive ? "cursor-pointer" : undefined}
      onClick={interactive ? onSelect : undefined}
    >
      {tooltip && <title>{tooltip}</title>}
      {selected && (
        <rect
          x={x - 5}
          y={y - 5}
          width={w + 10}
          height={h + 10}
          rx={20}
          className="ai-node-glow"
          style={{ fill: `rgb(${accent} / 0.14)` }}
        />
      )}
      <rect
        x={x}
        y={y}
        width={w}
        height={h}
        rx={16}
        strokeWidth={selected ? 1.8 : 1.1}
        style={{
          fill: selected ? "rgb(var(--brand-soft))" : "rgb(var(--surface))",
          stroke: selected ? `rgb(${accent})` : "rgb(var(--line))",
        }}
      />
      <rect
        x={x + 12}
        y={y + 14}
        width={3.5}
        height={h - 28}
        rx={1.75}
        opacity={selected ? 1 : 0.8}
        style={{ fill: `rgb(${accent})` }}
      />
      {step && (
        <text
          x={x + 26}
          y={y + 21}
          fontSize={9}
          fontWeight={700}
          letterSpacing="0.09em"
          style={{ fill: `rgb(${accent})` }}
        >
          {step}
        </text>
      )}
      {badge && (
        <text
          x={x + w - 14}
          y={y + 21}
          textAnchor="end"
          fontSize={8.5}
          fontWeight={700}
          letterSpacing="0.08em"
          opacity={0.9}
          style={{ fill: `rgb(${accent})` }}
        >
          {badge}
        </text>
      )}
      <text x={x + 26} y={y + 41} fontSize={14} fontWeight={600} style={{ fill: "rgb(var(--ink))" }}>
        {title}
      </text>
      {lines.map((line, index) => (
        <text
          key={line}
          x={x + 26}
          y={y + 59 + index * 16}
          fontSize={10.5}
          style={{ fill: "rgb(var(--muted))" }}
        >
          {line}
        </text>
      ))}
    </g>
  );
}

function FlowEdge({
  d,
  color = "var(--brand)",
  dotCount = 2,
  dotDur = 1.9,
  dotRadius = 3.4,
  dotOpacity = 1,
  width = 1.6,
}: {
  d: string;
  color?: string;
  dotCount?: number;
  dotDur?: number;
  dotRadius?: number;
  dotOpacity?: number;
  width?: number;
}) {
  return (
    <g>
      <path
        d={d}
        fill="none"
        strokeLinecap="round"
        strokeWidth={width}
        style={{ stroke: "rgb(var(--line))" }}
      />
      <path
        d={d}
        fill="none"
        strokeLinecap="round"
        strokeWidth={width}
        className="ai-flow-line"
        style={{ stroke: `rgb(${color} / 0.7)` }}
      />
      {Array.from({ length: dotCount }).map((_, index) => {
        const begin = -((dotDur / dotCount) * index);
        return (
          <g key={index}>
            <circle r={dotRadius * 2.1} style={{ fill: `rgb(${color} / 0.16)` }}>
              <animateMotion
                dur={`${dotDur}s`}
                begin={`${begin}s`}
                repeatCount="indefinite"
                path={d}
              />
            </circle>
            <circle r={dotRadius} fillOpacity={dotOpacity} style={{ fill: `rgb(${color})` }}>
              <animateMotion
                dur={`${dotDur}s`}
                begin={`${begin}s`}
                repeatCount="indefinite"
                path={d}
              />
            </circle>
          </g>
        );
      })}
    </g>
  );
}

const STAGE_X = [30, 262, 494, 726, 958, 1190];
const STAGE_CARD_W = 180;

function RequestPathDiagram({
  paused,
  selectedId,
  onSelect,
}: {
  paused: boolean;
  selectedId: string;
  onSelect: (id: string) => void;
}) {
  const svgRef = usePausableSvg(paused);
  return (
    <svg
      ref={svgRef}
      viewBox="0 0 1400 176"
      role="img"
      aria-label="Animated request path: signals, privacy redaction, hybrid RAG, LLM router, trust layer, and safe action. Dots travel between each stage."
      className="h-auto w-full"
    >
      {STAGE_X.slice(0, -1).map((x, index) => (
        <FlowEdge
          key={index}
          d={`M ${x + STAGE_CARD_W} 88 L ${STAGE_X[index + 1]} 88`}
          dotDur={1.7}
        />
      ))}
      {STAGES.map((stage, index) => (
        <SvgCard
          key={stage.id}
          x={STAGE_X[index]}
          y={42}
          w={STAGE_CARD_W}
          h={92}
          step={stage.step}
          title={stage.title}
          lines={[stage.line1, stage.line2]}
          selected={selectedId === stage.id}
          interactive
          onSelect={() => onSelect(stage.id)}
          tooltip={`${stage.title} — ${stage.tagline}`}
        />
      ))}
    </svg>
  );
}

function ProviderDiagram({
  paused,
  groqReady,
  geminiReady,
  groqModel,
  geminiModel,
}: {
  paused: boolean;
  groqReady?: boolean;
  geminiReady?: boolean;
  groqModel: string;
  geminiModel: string;
}) {
  const svgRef = usePausableSvg(paused);
  const readinessBadge = (ready?: boolean, fallback?: string) =>
    ready == null ? fallback : ready ? "KEY SET" : "NO KEY";
  return (
    <svg
      ref={svgRef}
      viewBox="0 0 1320 344"
      role="img"
      aria-label="Animated LLM router diagram: a redacted prompt enters the router, which tries Groq primary, falls back to Gemini, then to a deterministic rule response. The chosen answer flows into the trust layer and audit log."
      className="h-auto w-full"
    >
      <FlowEdge d="M 234 170 C 266 170 264 60 300 60" dotDur={2.2} />
      <FlowEdge d="M 234 170 L 300 170" color="var(--info)" dotDur={1.5} />
      <FlowEdge d="M 234 170 C 266 170 264 280 300 280" color="var(--warning)" dotDur={2.2} />
      <FlowEdge
        d="M 390 98 C 378 110 378 120 390 132"
        color="var(--warning)"
        dotCount={1}
        dotDur={1.4}
        dotRadius={3}
      />
      <FlowEdge
        d="M 390 208 C 378 220 378 230 390 242"
        color="var(--warning)"
        dotCount={1}
        dotDur={1.4}
        dotRadius={3}
      />
      <FlowEdge d="M 720 60 C 812 60 800 140 880 140" dotDur={2.6} />
      <FlowEdge d="M 720 170 L 880 170" color="var(--info)" dotDur={2.0} />
      <FlowEdge d="M 720 280 C 812 280 800 200 880 200" color="var(--warning)" dotDur={2.6} />
      <text x={404} y={120} fontSize={9.5} fontWeight={600} style={{ fill: "rgb(var(--warning-fg))" }}>
        429 / error → next
      </text>
      <text x={404} y={230} fontSize={9.5} fontWeight={600} style={{ fill: "rgb(var(--warning-fg))" }}>
        both fail → rules
      </text>

      <SvgCard
        x={20}
        y={120}
        w={214}
        h={100}
        step="ROUTING HUB"
        title="LLM router"
        lines={["Redacted prompt in", "Safe system prompt"]}
        tooltip="The single entry point for every model call. It redacts the prompt, chooses providers in order and records the result."
      />
      <SvgCard
        x={300}
        y={22}
        w={420}
        h={76}
        step="PRIMARY · GROQ"
        title="Groq · primary"
        lines={[`${groqModel} · retries transient errors once`, "429 honors Retry-After cooldown"]}
        badge={readinessBadge(groqReady, "PRIMARY")}
        tooltip="Primary provider. One transient retry; rate limits put the provider on cooldown."
      />
      <SvgCard
        x={300}
        y={132}
        w={420}
        h={76}
        step="FALLBACK · GEMINI"
        title="Gemini · fallback"
        lines={[`${geminiModel} · privacy-gated route`, "Skipped for sensitive payloads by default"]}
        accent="var(--info)"
        badge={readinessBadge(geminiReady, "FALLBACK")}
        tooltip="Secondary provider, used only when Groq fails and the payload is allowed to leave the primary provider."
      />
      <SvgCard
        x={300}
        y={242}
        w={420}
        h={76}
        step="LAST RESORT · RULES"
        title="Deterministic fallback"
        lines={["rule-grounded-v1 · 0 tokens · always on", "Rule-grounded JSON or safe plain text"]}
        accent="var(--warning)"
        badge="ALWAYS ON"
        tooltip="Rule-grounded response generated locally with zero tokens and zero network calls."
      />
      <SvgCard
        x={880}
        y={132}
        w={420}
        h={76}
        step="VERIFY & RECORD"
        title="Trust layer + audit log"
        lines={["Verify numbers & URLs against the KB", "Record provider · model · latency · tokens"]}
        accent="var(--success)"
        tooltip="Whichever provider answers, the result is labelled with its source and verified before the user sees it."
      />
    </svg>
  );
}

function AutopilotDiagram({ paused }: { paused: boolean }) {
  const svgRef = usePausableSvg(paused);
  return (
    <svg
      ref={svgRef}
      viewBox="0 0 1320 386"
      role="img"
      aria-label="Animated autopilot loop: a 60 second database tick detects new signals, runs deterministic triage, checks the budget, optionally makes one compact LLM call, then follows an audited action ladder and records everything for the handover summary."
      className="h-auto w-full"
    >
      <FlowEdge d="M 264 72 L 324 72" dotDur={1.7} />
      <FlowEdge d="M 588 72 L 648 72" dotDur={1.7} />
      <FlowEdge d="M 920 72 L 980 72" dotDur={1.7} />
      <FlowEdge
        d="M 456 116 L 456 158"
        color="var(--muted)"
        dotCount={1}
        dotDur={1.4}
        dotRadius={3}
      />
      <FlowEdge d="M 1140 116 C 1140 186 1155 194 1155 264" dotDur={2.8} />
      <FlowEdge d="M 1010 313 L 950 313" dotDur={1.7} />
      <FlowEdge d="M 640 313 L 580 313" dotDur={1.7} />
      <FlowEdge d="M 320 313 L 260 313" dotDur={1.7} />
      <FlowEdge
        d="M 20 313 C 6 313 6 72 20 72"
        color="var(--muted)"
        dotCount={1}
        dotDur={5}
        dotRadius={2.8}
        dotOpacity={0.85}
      />
      <text
        x={618}
        y={60}
        textAnchor="middle"
        fontSize={8.5}
        fontWeight={700}
        letterSpacing="0.08em"
        style={{ fill: "rgb(var(--muted))" }}
      >
        YES
      </text>
      <text
        x={468}
        y={142}
        fontSize={8.5}
        fontWeight={700}
        letterSpacing="0.08em"
        style={{ fill: "rgb(var(--muted))" }}
      >
        NO
      </text>
      <text x={1166} y={196} fontSize={9.5} style={{ fill: "rgb(var(--muted))" }}>
        if allowed
      </text>

      <SvgCard
        x={20}
        y={28}
        w={244}
        h={88}
        step="01 · TIMER"
        title="Tick every 60 s"
        lines={["Cheap DB scan", "No LLM call by default"]}
        tooltip="Every tick is a cheap database query. With no new signals it costs zero tokens and zero model calls."
      />
      <SvgCard
        x={324}
        y={28}
        w={264}
        h={88}
        step="02 · DETECT"
        title="New signal?"
        lines={["Critical event · lockdown", "Active incident · stale device"]}
        accent="var(--info)"
        tooltip="Looks for critical Guard events, lockdowns, active incidents, stale armed devices and missing GD drafts."
      />
      <SvgCard
        x={648}
        y={28}
        w={272}
        h={88}
        step="03 · RULES FIRST"
        title="Deterministic triage"
        lines={["Severity & draft candidates", "Zero tokens, always safe"]}
        tooltip="Rules classify severity before any model is considered, so the LLM is only used when an event is genuinely ambiguous."
      />
      <SvgCard
        x={980}
        y={28}
        w={320}
        h={88}
        step="04 · BUDGET GUARD"
        title="Budget & cap check"
        lines={["Calls · tokens · 90 s interval", "Over budget → rule fallback"]}
        tooltip="Daily call and token caps, the 90 second minimum interval and provider cooldowns are checked before any model call."
      />
      <SvgCard
        x={324}
        y={158}
        w={264}
        h={72}
        step="QUIET TICK"
        title="0 tokens · 0 calls"
        lines={["Just update last_tick_at"]}
        accent="var(--muted)"
        tooltip="Nothing new: the engine updates the tick timestamp and returns without touching an LLM."
      />
      <SvgCard
        x={1010}
        y={264}
        w={290}
        h={98}
        step="05 · OPTIONAL LLM"
        title="Compact triage call"
        lines={["Only if ambiguous & budget allows", "≤ 350 output tokens · logged"]}
        tooltip="At most one compact triage call per tick, with a truncated digest and a capped output length."
      />
      <SvgCard
        x={640}
        y={264}
        w={310}
        h={98}
        step="06 · ACTION LADDER"
        title="Audited actions only"
        lines={["Notify admins · check-in · draft GD", "TextBee SMS if consent + caps"]}
        tooltip="Each action is audited: notify admins, queue a check-in, draft a DRAFT-ONLY GD, and optionally escalate to a consented emergency contact."
      />
      <SvgCard
        x={320}
        y={264}
        w={260}
        h={98}
        step="07 · TRACE"
        title="Audit & activity"
        lines={["Tokens, provider, status", "Per-action record"]}
        tooltip="Every action and AI call lands in the Autopilot activity feed with tokens used and outcome status."
      />
      <SvgCard
        x={20}
        y={264}
        w={240}
        h={98}
        step="08 · HANDOVER"
        title="Resume & handover"
        lines={["Operator disarms", "Summary of what AI did"]}
        tooltip="When an admin resumes control, a handover summary lists everything the autopilot did while they were away."
      />
    </svg>
  );
}

function MlDiagram({ paused }: { paused: boolean }) {
  const svgRef = usePausableSvg(paused);
  return (
    <svg
      ref={svgRef}
      viewBox="0 0 1320 178"
      role="img"
      aria-label="Animated explainable ML flow: 561 sensor features feed an activity classifier, an anomaly detector, and an explainable output with top weighted signals and a readable rule trace."
      className="h-auto w-full"
    >
      <FlowEdge d="M 298 89 L 362 89" dotDur={1.8} />
      <FlowEdge d="M 662 89 L 726 89" dotDur={1.8} />
      <FlowEdge d="M 1004 89 L 1068 89" dotDur={1.8} />

      <SvgCard
        x={20}
        y={42}
        w={278}
        h={94}
        step="01 · SENSOR WINDOW"
        title="561 motion features"
        lines={["Feature window from sensors", "Scaled before inference"]}
        accent="var(--info)"
        tooltip="A 561-dimension window of motion features is validated and scaled before it reaches any model."
      />
      <SvgCard
        x={362}
        y={42}
        w={300}
        h={94}
        step="02 · ACTIVITY"
        title="Activity classifier"
        lines={["UCI HAR model → label", "Confidence + uncertainty note"]}
        tooltip="Classifies device motion context with a trained UCI HAR model and reports a confidence score."
      />
      <SvgCard
        x={726}
        y={42}
        w={278}
        h={94}
        step="03 · ANOMALY"
        title="Anomaly detector"
        lines={["Unusual motion signal", "Anomaly score from the model"]}
        accent="var(--warning)"
        tooltip="Flags unusual motion and reports an anomaly score. It never identifies a person or accuses anyone."
      />
      <SvgCard
        x={1068}
        y={42}
        w={232}
        h={94}
        step="04 · EXPLAIN"
        title="Explainable output"
        lines={["Top weighted signals", "Rule trace, no accusation"]}
        accent="var(--success)"
        tooltip="Feature importance exposes the top contributing signals so the context can be reviewed, not blindly trusted."
      />
    </svg>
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
  const [selectedId, setSelectedId] = useState("router");
  const [refreshing, setRefreshing] = useState(false);

  useEffect(() => {
    if (window.matchMedia("(prefers-reduced-motion: reduce)").matches) {
      setPaused(true);
    }
  }, []);

  const llm = monitoring?.llm_config;
  const stats = monitoring?.ai_stats;
  const ml = monitoring?.ml_stats;
  const interactions = monitoring?.recent_interactions ?? [];
  const latestHop = interactions[0];
  const fallbackRate =
    stats && stats.total_requests > 0
      ? Math.round((stats.fallback_requests / stats.total_requests) * 100)
      : 0;

  const activeSources = useMemo(
    () => knowledge.filter((doc) => doc.is_active).length,
    [knowledge]
  );

  const primaryLabel = humanize(llm?.primary_provider ?? "groq");
  const fallbackLabel = humanize(llm?.fallback_provider ?? "gemini");
  const autopilotArmed = autopilotStatus?.armed ?? false;
  const usage = autopilotStatus?.usage;

  const activeIndex = Math.max(
    0,
    STAGES.findIndex((stage) => stage.id === selectedId)
  );
  const activeStage = STAGES[activeIndex] ?? STAGES[3];
  const ActiveIcon = activeStage.icon;

  const handleRefresh = async () => {
    if (refreshing) return;
    setRefreshing(true);
    try {
      await onRefresh();
    } finally {
      setRefreshing(false);
    }
  };

  const providerLanes: Array<{
    label: string;
    ready: boolean | null;
    detail: string;
    note: string;
  }> = [
    {
      label: "Groq · primary",
      ready: llm ? llm.groq_configured : null,
      detail: `${llm?.groq_model || "openai/gpt-oss-120b"} · ${compactNumber(
        monitoring?.provider_breakdown?.groq ?? 0
      )} calls recorded`,
      note: "One transient retry. HTTP 429 honors Retry-After and cools the provider down.",
    },
    {
      label: "Gemini · fallback",
      ready: llm ? llm.gemini_configured : null,
      detail: `${llm?.gemini_model || "gemini-3.5-flash-lite"} · ${compactNumber(
        monitoring?.provider_breakdown?.gemini ?? 0
      )} calls recorded`,
      note: "Privacy-gated: sensitive incident data is never sent here unless explicitly allowed.",
    },
    {
      label: "Deterministic · last resort",
      ready: true,
      detail: `rule-grounded-v1 · ${compactNumber(
        monitoring?.provider_breakdown?.deterministic_fallback ?? 0
      )} calls recorded`,
      note: "Zero tokens, zero network. Works with no API key, after quota limits and during provider outages.",
    },
  ];

  return (
    <div className={classNames("space-y-4 animate-fade-in", paused && "flow-paused")}>
      <PageHeader
        eyebrow="Administration"
        title="AI pipeline"
        description="An animated map of how Guardian AI handles everything behind the scenes: signals in, privacy redaction, grounded retrieval, model routing, verification and audited action."
        actions={
          <>
            <button
              type="button"
              className="btn-soft"
              onClick={() => setPaused((current) => !current)}
              aria-pressed={paused}
            >
              {paused ? <Play className="h-4 w-4" /> : <Pause className="h-4 w-4" />}
              {paused ? "Resume motion" : "Pause motion"}
            </button>
            <button
              type="button"
              className="btn-soft"
              onClick={() => void handleRefresh()}
              disabled={refreshing}
            >
              <RefreshCw className={classNames("h-4 w-4", refreshing && "animate-spin")} />
              {refreshing ? "Refreshing" : "Refresh"}
            </button>
          </>
        }
      />

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard
          label="Model routing"
          value={monitoring ? `${primaryLabel} → ${fallbackLabel}` : "—"}
          hint={
            llm
              ? `${llm.groq_model || "groq"} primary · ${llm.gemini_model || "gemini"} fallback`
              : "Waiting for AI monitoring"
          }
          icon={<Waypoints className="h-4 w-4" />}
        />
        <StatCard
          label="Requests handled"
          value={stats ? compactNumber(stats.total_requests) : "—"}
          hint={
            stats
              ? `${fallbackRate}% fallback · ${stats.avg_latency_ms} ms avg latency`
              : "Waiting for AI monitoring"
          }
          icon={<Sparkles className="h-4 w-4" />}
        />
        <StatCard
          label="ML context"
          value={ml ? (ml.models_loaded ? "Loaded" : "Offline") : "—"}
          hint={
            ml
              ? `${ml.model_version || "unknown version"} · ${compactNumber(
                  ml.total_inferences
                )} inferences`
              : "Waiting for model telemetry"
          }
          tone={ml ? (ml.models_loaded ? "success" : "warning") : "default"}
          icon={<Cpu className="h-4 w-4" />}
        />
        <StatCard
          label="Autopilot"
          value={autopilotStatus ? (autopilotArmed ? "On duty" : "Standby") : "—"}
          hint={
            usage
              ? `${usage.calls_today}/${usage.calls_cap} calls · ${compactNumber(
                  usage.tokens_today
                )}/${compactNumber(usage.tokens_cap)} tokens today`
              : "Manual handover · budget-capped"
          }
          tone={autopilotArmed ? "success" : "default"}
          icon={<Bot className="h-4 w-4" />}
        />
      </div>

      <section className="panel p-4 md:p-5">
        <SectionHeading
          title="The request path — from signal to safe action"
          description="Click any step to see what happens there. Dots move left to right, one hop per request."
          actions={
            <span className="inline-flex items-center gap-1.5 rounded-full border border-line bg-subtle px-2.5 py-1 text-xs text-muted">
              <MousePointerClick className="h-3.5 w-3.5" />
              Interactive steps
            </span>
          }
        />

        <div className="mt-4 overflow-x-auto pb-1 thin-scrollbar">
          <div className="min-w-[980px]">
            <RequestPathDiagram paused={paused} selectedId={selectedId} onSelect={setSelectedId} />
          </div>
        </div>

        <div className="mt-2 flex flex-wrap items-center gap-x-4 gap-y-1.5 text-xs text-muted">
          <span className="inline-flex items-center gap-1.5">
            <span className="h-2 w-2 rounded-full bg-brand" />
            {paused
              ? "Motion paused. Resume to watch requests travel."
              : "Each dot is one request moving to the next stage."}
          </span>
          {latestHop && (
            <span>
              Latest hop: {humanize(latestHop.feature)} via {latestHop.provider}/
              {latestHop.model_name} · {latestHop.latency_ms} ms
            </span>
          )}
          <span>
            {knowledge.length > 0
              ? `${activeSources}/${knowledge.length} verified knowledge sources active`
              : "Verified knowledge base"}
          </span>
        </div>

        <div className="mt-4 grid gap-4 border-t border-line pt-4 lg:grid-cols-[minmax(0,1.25fr)_minmax(0,1fr)]">
          <div className="rounded-xl border border-line bg-subtle p-4">
            <div className="flex items-start gap-3">
              <span className="grid h-10 w-10 shrink-0 place-items-center rounded-xl bg-brand-soft text-brand-strong">
                <ActiveIcon className="h-5 w-5" />
              </span>
              <div className="min-w-0">
                <p className="g-label">Step {String(activeIndex + 1).padStart(2, "0")}</p>
                <h3 className="mt-0.5 text-base font-semibold text-ink">{activeStage.title}</h3>
                <p className="mt-0.5 text-xs text-muted">{activeStage.tagline}</p>
              </div>
            </div>
            <p className="mt-3 text-sm leading-6 text-muted">{activeStage.summary}</p>
            <ul className="mt-3 space-y-2">
              {activeStage.bullets.map((bullet) => (
                <li key={bullet} className="flex gap-2 text-sm leading-6 text-ink">
                  <CircleDot className="mt-1 h-3.5 w-3.5 shrink-0 text-brand" />
                  <span>{bullet}</span>
                </li>
              ))}
            </ul>
            <p className="mt-3 break-words rounded-lg border border-line bg-surface px-3 py-2 font-mono text-[11px] leading-5 text-muted">
              {activeStage.code}
            </p>
          </div>

          <div>
            <p className="g-label mb-2">Pipeline steps</p>
            <div className="grid gap-2">
              {STAGES.map((stage, index) => {
                const Icon = stage.icon;
                const active = stage.id === activeStage.id;
                return (
                  <button
                    key={stage.id}
                    type="button"
                    onClick={() => setSelectedId(stage.id)}
                    aria-pressed={active}
                    className={classNames(
                      "flex w-full items-center gap-3 rounded-xl border px-3 py-2.5 text-left transition",
                      active
                        ? "border-brand/40 bg-brand-soft/70 shadow-sm"
                        : "border-line bg-surface hover:bg-subtle"
                    )}
                  >
                    <span
                      className={classNames(
                        "grid h-8 w-8 shrink-0 place-items-center rounded-lg text-xs font-semibold tabular",
                        active ? "bg-brand text-brand-fg" : "bg-subtle text-muted"
                      )}
                    >
                      {String(index + 1).padStart(2, "0")}
                    </span>
                    <span className="min-w-0 flex-1">
                      <span className="block truncate text-sm font-medium text-ink">
                        {stage.title}
                      </span>
                      <span className="block truncate text-xs text-muted">{stage.tagline}</span>
                    </span>
                    <Icon
                      className={classNames(
                        "h-4 w-4 shrink-0",
                        active ? "text-brand-strong" : "text-muted"
                      )}
                    />
                  </button>
                );
              })}
            </div>
          </div>
        </div>
      </section>

      <section className="panel p-4 md:p-5">
        <SectionHeading
          title="Inside the LLM router"
          description="One redacted prompt, three levels of resilience. Providers are tried in order; the first healthy one answers and the response is labelled with its provider, model and fallback state."
          actions={
            <button
              type="button"
              className="btn-ghost border border-line"
              onClick={() => onNavigate("monitoring")}
            >
              AI health
              <ArrowUpRight className="h-3.5 w-3.5" />
            </button>
          }
        />
        <div className="mt-4 overflow-x-auto pb-1 thin-scrollbar">
          <div className="min-w-[1040px]">
            <ProviderDiagram
              paused={paused}
              groqReady={llm?.groq_configured}
              geminiReady={llm?.gemini_configured}
              groqModel={llm?.groq_model || "openai/gpt-oss-120b"}
              geminiModel={llm?.gemini_model || "gemini-3.5-flash-lite"}
            />
          </div>
        </div>
        <div className="mt-3 grid gap-3 border-t border-line pt-4 sm:grid-cols-3">
          {providerLanes.map((lane) => (
            <div key={lane.label} className="rounded-xl border border-line bg-subtle p-3">
              <div className="flex flex-wrap items-center justify-between gap-2">
                <p className="text-sm font-medium text-ink">{lane.label}</p>
                <Badge
                  className={
                    lane.ready === true
                      ? severityTone("success")
                      : lane.ready === false
                        ? severityTone("warning")
                        : ""
                  }
                >
                  {lane.ready === true ? "Ready" : lane.ready === false ? "No key" : "No telemetry"}
                </Badge>
              </div>
              <p className="mt-1 text-xs text-muted">{lane.detail}</p>
              <p className="mt-1.5 text-xs leading-5 text-muted">{lane.note}</p>
            </div>
          ))}
        </div>
      </section>

      <section className="panel p-4 md:p-5">
        <SectionHeading
          title="The autopilot loop — when admins hand over"
          description="A manually armed, budget-capped duty officer. Every tick starts with a cheap database scan; the model is only asked when ambiguous signals appear and the budget allows."
          actions={
            <div className="flex flex-wrap items-center gap-2">
              <span className="inline-flex items-center gap-1.5 text-xs text-muted">
                <span
                  className={classNames(
                    "h-2 w-2 rounded-full",
                    autopilotArmed ? "bg-success" : "bg-muted"
                  )}
                />
                {autopilotStatus
                  ? `${autopilotArmed ? "On duty" : "Standby"} · ${autopilotStatus.config.autonomy} mode`
                  : "Telemetry unavailable"}
              </span>
              <button
                type="button"
                className="btn-ghost border border-line"
                onClick={() => onNavigate("automation")}
              >
                AI autopilot
                <ArrowUpRight className="h-3.5 w-3.5" />
              </button>
            </div>
          }
        />
        <div className="mt-4 overflow-x-auto pb-1 thin-scrollbar">
          <div className="min-w-[1040px]">
            <AutopilotDiagram paused={paused} />
          </div>
        </div>
        {usage && (
          <div className="mt-3 flex flex-wrap items-center gap-x-3 gap-y-1.5 border-t border-line pt-4 text-xs text-muted">
            <span>
              {usage.calls_today}/{usage.calls_cap} calls today
            </span>
            <span>·</span>
            <span>
              {compactNumber(usage.tokens_today)}/{compactNumber(usage.tokens_cap)} tokens today
            </span>
            <span>·</span>
            <span>
              {usage.actions_last_hour}/{usage.actions_cap} actions last hour
            </span>
            {autopilotStatus?.last_tick_at && (
              <>
                <span>·</span>
                <span>last tick {relativeTime(autopilotStatus.last_tick_at)}</span>
              </>
            )}
            {autopilotArmed && autopilotStatus && autopilotStatus.elapsed_seconds > 0 && (
              <>
                <span>·</span>
                <span>on duty for {formatDuration(autopilotStatus.elapsed_seconds)}</span>
              </>
            )}
          </div>
        )}
      </section>

      <section className="panel p-4 md:p-5">
        <SectionHeading
          title="Explainable ML — context, never an accusation"
          description="Trained models read motion context and flag anomalies; they never label a person or declare a phone stolen. Every score ships with its top weighted signals."
          actions={
            <Badge className={ml?.models_loaded ? severityTone("success") : ""}>
              {ml ? (ml.models_loaded ? "Models loaded" : "Models offline") : "No telemetry"}
            </Badge>
          }
        />
        <div className="mt-4 overflow-x-auto pb-1 thin-scrollbar">
          <div className="min-w-[900px]">
            <MlDiagram paused={paused} />
          </div>
        </div>
        <div className="mt-3 grid gap-3 border-t border-line pt-4 sm:grid-cols-3">
          <div className="panel-soft p-3">
            <p className="g-label">Activity classifier</p>
            <p className="mt-1 text-sm font-medium text-ink">
              {ml?.best_activity_classifier || (ml ? "Not reported" : "—")}
            </p>
            <p className="mt-1 text-xs text-muted">
              UCI HAR motion window · {ml ? compactNumber(ml.total_inferences) : "—"} total
              inferences
            </p>
          </div>
          <div className="panel-soft p-3">
            <p className="g-label">Anomaly detector</p>
            <p className="mt-1 text-sm font-medium text-ink">
              {ml?.best_anomaly_detector || (ml ? "Not reported" : "—")}
            </p>
            <p className="mt-1 text-xs text-muted">
              Confidence under 0.65 adds an explicit uncertainty notice instead of a confident
              verdict.
            </p>
          </div>
          <div className="panel-soft p-3">
            <p className="g-label">Rule baseline</p>
            <p className="mt-1 text-sm font-medium text-ink">Readiness trace</p>
            <p className="mt-1 text-xs text-muted">
              Narrative 20 · IMEI 25 · device 15 · location 15 · checklist 15 · timeline 10.
            </p>
          </div>
        </div>
        <p className="mt-3 text-xs leading-5 text-muted">
          Sensor context is never proof of theft. The deterministic rule baseline measures
          documentation completeness only; only the owner can confirm whether a device was lost or
          stolen.
        </p>
      </section>

      <div className="grid gap-4 xl:grid-cols-2">
        <section className="panel p-4 md:p-5">
          <SectionHeading
            title="Guardrails that never switch off"
            description="These rules are enforced in code, not just in the prompt."
          />
          <ul className="mt-3 grid gap-2.5">
            {GUARDRAILS.map((rail) => {
              const Icon = rail.icon;
              return (
                <li
                  key={rail.title}
                  className="flex gap-3 rounded-xl border border-line bg-subtle p-3"
                >
                  <span className="mt-0.5 grid h-7 w-7 shrink-0 place-items-center rounded-lg bg-brand-soft text-brand-strong">
                    <Icon className="h-4 w-4" />
                  </span>
                  <span className="min-w-0">
                    <span className="block text-sm font-medium text-ink">{rail.title}</span>
                    <span className="mt-0.5 block text-xs leading-5 text-muted">{rail.detail}</span>
                  </span>
                </li>
              );
            })}
          </ul>
          <div className="mt-4 flex flex-wrap gap-2 border-t border-line pt-4">
            {[
              { label: "AI health", tab: "monitoring" as TabId },
              { label: "AI autopilot", tab: "automation" as TabId },
              { label: "Knowledge base", tab: "knowledge" as TabId },
              { label: "Audit log", tab: "audit" as TabId },
            ].map((link) => (
              <button
                key={link.tab}
                type="button"
                className="btn-ghost border border-line"
                onClick={() => onNavigate(link.tab)}
              >
                {link.label}
                <ArrowUpRight className="h-3.5 w-3.5" />
              </button>
            ))}
          </div>
        </section>

        <section className="panel overflow-hidden">
          <div className="border-b border-line p-4 md:p-5">
            <SectionHeading
              title="Latest AI hops behind the scenes"
              description="The newest recorded interactions from AI monitoring: provider, model, latency, tokens and fallback state."
            />
          </div>
          {interactions.length === 0 ? (
            <div className="px-4 py-10 text-center">
              <Sparkles className="mx-auto h-6 w-6 text-muted" />
              <p className="mt-2 text-sm font-medium text-ink">No AI hops recorded yet</p>
              <p className="mx-auto mt-1 max-w-sm text-xs leading-5 text-muted">
                Generate an operations briefing, open an incident dossier or let the autopilot run a
                tick — the live hops will appear here.
              </p>
            </div>
          ) : (
            <div className="divide-y divide-line">
              {interactions.slice(0, 6).map((item) => (
                <div
                  key={item.id}
                  className="flex flex-wrap items-center gap-x-3 gap-y-1.5 px-4 py-2.5 md:px-5"
                >
                  <span className="grid h-8 w-8 shrink-0 place-items-center rounded-lg bg-brand-soft text-brand-strong">
                    <Sparkles className="h-4 w-4" />
                  </span>
                  <span className="min-w-0 flex-1">
                    <span className="block truncate text-sm font-medium text-ink">
                      {humanize(item.feature)}
                    </span>
                    <span className="block truncate text-xs text-muted">
                      {item.provider}/{item.model_name} · {item.latency_ms} ms ·{" "}
                      {compactNumber(item.prompt_tokens + item.completion_tokens)} tokens ·{" "}
                      {relativeTime(item.created_at)}
                    </span>
                  </span>
                  {item.used_fallback && (
                    <Badge className={severityTone("warning")}>Fallback</Badge>
                  )}
                  <Badge
                    className={
                      item.status === "success" ? severityTone("success") : severityTone("warning")
                    }
                  >
                    {humanize(item.status)}
                  </Badge>
                </div>
              ))}
            </div>
          )}
        </section>
      </div>
    </div>
  );
}
