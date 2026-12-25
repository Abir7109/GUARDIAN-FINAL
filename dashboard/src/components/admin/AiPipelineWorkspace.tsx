"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import {
  Activity,
  ArrowUpRight,
  Bot,
  CheckCircle2,
  ChevronRight,
  Database,
  FileText,
  GitBranch,
  LockKeyhole,
  Pause,
  Play,
  RefreshCw,
  ScanSearch,
  ShieldAlert,
  ShieldCheck,
  Sparkles,
  type LucideIcon,
} from "lucide-react";
import type { AIMonitoring, AutopilotStatus, KnowledgeDoc } from "@/lib/api";
import {
  classNames,
  compactNumber,
  formatDuration,
  humanize,
  relativeTime,
} from "@/lib/admin-ui";
import type { TabId } from "@/lib/navigation";

type StageId = "signals" | "context" | "rag" | "router" | "trust" | "action";

type Stage = {
  id: StageId;
  step: string;
  title: string;
  sub: string;
  tagline: string;
  accent: string;
  icon: LucideIcon;
  x: number;
  y: number;
  core?: boolean;
};

const STAGES: Stage[] = [
  {
    id: "signals",
    step: "01",
    title: "Signals",
    sub: "Guards · cases · asks",
    tagline: "Where every request starts",
    accent: "#5eead4",
    icon: Activity,
    x: 140,
    y: 372,
  },
  {
    id: "context",
    step: "02",
    title: "Redact",
    sub: "IMEI · phone · GPS",
    tagline: "Mask sensitive fields before any model",
    accent: "#60a5fa",
    icon: ScanSearch,
    x: 305,
    y: 282,
  },
  {
    id: "rag",
    step: "03",
    title: "Retrieve",
    sub: "Verified KB only",
    tagline: "Hybrid BM25 + vector retrieval",
    accent: "#c084fc",
    icon: Database,
    x: 480,
    y: 232,
  },
  {
    id: "router",
    step: "04",
    title: "LLM Router",
    sub: "Groq → Gemini → rules",
    tagline: "Failover chain with deterministic fallback",
    accent: "#4ade80",
    icon: GitBranch,
    x: 650,
    y: 352,
    core: true,
  },
  {
    id: "trust",
    step: "05",
    title: "Verify",
    sub: "Numbers & URLs",
    tagline: "Helplines and links checked against sources",
    accent: "#fbbf24",
    icon: ShieldCheck,
    x: 825,
    y: 238,
  },
  {
    id: "action",
    step: "06",
    title: "Safe Action",
    sub: "Draft only · audited",
    tagline: "Advisory output, never auto-filed",
    accent: "#fb7185",
    icon: FileText,
    x: 1000,
    y: 312,
  },
];

const ORBIT_PATH = "M 815 352 A 165 62 0 1 1 485 352 A 165 62 0 1 1 815 352";

const INPUTS: Array<{
  label: string;
  d: string;
  accent: string;
  labelX: number;
  labelY: number;
}> = [
  {
    label: "GUARD",
    d: "M 2 252 C 40 252 50 322 92 350",
    accent: "#5eead4",
    labelX: 8,
    labelY: 242,
  },
  {
    label: "CASES",
    d: "M 2 336 C 28 336 38 360 56 370",
    accent: "#60a5fa",
    labelX: 8,
    labelY: 327,
  },
  {
    label: "ASKS",
    d: "M 2 430 C 40 430 52 396 94 390",
    accent: "#fbbf24",
    labelX: 8,
    labelY: 421,
  },
];

const CONDUITS: Array<{ d: string; accent: string; dots: number; dur: number }> = [
  { d: "M 182 354 C 214 348 230 316 260 300", accent: "#60a5fa", dots: 2, dur: 2 },
  { d: "M 349 262 C 374 258 402 254 436 250", accent: "#c084fc", dots: 2, dur: 2 },
  { d: "M 524 248 C 566 260 564 306 594 329", accent: "#4ade80", dots: 3, dur: 2.2 },
  { d: "M 706 327 C 742 318 752 282 781 256", accent: "#fbbf24", dots: 2, dur: 2 },
  { d: "M 870 256 C 906 266 924 282 956 292", accent: "#fb7185", dots: 2, dur: 2 },
];

const OUTPUTS: Array<{
  label: string;
  d: string;
  accent: string;
  labelX: number;
  labelY: number;
}> = [
  {
    label: "DRAFT",
    d: "M 1042 292 C 1090 282 1136 262 1194 256",
    accent: "#fb7185",
    labelX: 1192,
    labelY: 246,
  },
  {
    label: "ADMIN",
    d: "M 1052 323 C 1096 332 1140 324 1194 318",
    accent: "#4ade80",
    labelX: 1192,
    labelY: 308,
  },
  {
    label: "AUDIT",
    d: "M 1020 340 C 1076 366 1138 370 1194 382",
    accent: "#fbbf24",
    labelX: 1192,
    labelY: 398,
  },
];

const SHARDS: Array<{ x: number; y: number; r: number; dur: number; delay: number }> = [
  { x: 58, y: 194, r: 2.5, dur: 6.2, delay: 0 },
  { x: 248, y: 116, r: 2, dur: 7.4, delay: 1.2 },
  { x: 588, y: 112, r: 2.2, dur: 5.8, delay: 0.6 },
  { x: 762, y: 148, r: 2, dur: 8.1, delay: 2.1 },
  { x: 1112, y: 188, r: 2.5, dur: 6.6, delay: 1.5 },
  { x: 944, y: 468, r: 2, dur: 7.2, delay: 0.9 },
  { x: 332, y: 474, r: 2.2, dur: 6.8, delay: 2.6 },
  { x: 566, y: 498, r: 2, dur: 8.4, delay: 1.8 },
];

function providerColor(provider?: string | null): string {
  const value = (provider ?? "").toLowerCase();
  if (value.includes("groq")) return "#4ade80";
  if (value.includes("gemini")) return "#60a5fa";
  if (value.includes("rule") || value.includes("determin")) return "#fbbf24";
  return "#5eead4";
}

function providerShort(provider?: string | null): string {
  const value = (provider ?? "").toLowerCase();
  if (value.includes("groq")) return "GROQ";
  if (value.includes("gemini")) return "GEM";
  if (value.includes("rule") || value.includes("determin")) return "RULE";
  return humanize(provider).toUpperCase().slice(0, 6);
}

function StageGlyph({ id, accent }: { id: StageId; accent: string }) {
  if (id === "signals") {
    return <path d="M -8 0 H -4 L -2 -5.5 L 2 5.5 L 4 0 H 8" />;
  }
  if (id === "context") {
    return (
      <>
        <rect x={-5.5} y={-1.5} width={11} height={9} rx={2} />
        <path d="M -3.5 -1.5 V -4.2 a3.5 3.5 0 0 1 7 0 V -1.5" />
      </>
    );
  }
  if (id === "rag") {
    return (
      <>
        <ellipse cx={0} cy={-5.5} rx={6} ry={2.5} />
        <path d="M -6 -5.5 V 4.5 a6 2.5 0 0 0 12 0 V -5.5" />
        <path d="M -6 -0.5 a6 2.5 0 0 0 12 0" />
      </>
    );
  }
  if (id === "router") {
    return (
      <>
        <path d="M -7 0 L -3.5 -6 H 3.5 L 7 0 L 3.5 6 H -3.5 Z" />
        <circle cx={0} cy={0} r={1.8} fill={accent} stroke="none" />
      </>
    );
  }
  if (id === "trust") {
    return (
      <>
        <path d="M 0 -8 L 7 -5 V 0 C 7 4 4 6.5 0 8 C -4 6.5 -7 4 -7 0 V -5 Z" />
        <path d="M -3 0.2 L -0.6 2.6 L 3.4 -2" />
      </>
    );
  }
  return (
    <>
      <path d="M -5 -7 H 2 L 6 -3 V 7 H -5 Z" />
      <path d="M 2 -7 V -3 H 6" />
      <path d="M -2 -1 H 3" />
      <path d="M -2 3 H 3" />
    </>
  );
}

function FlowEdge({
  d,
  accent,
  paused,
  dots = 2,
  dur = 2.1,
}: {
  d: string;
  accent: string;
  paused: boolean;
  dots?: number;
  dur?: number;
}) {
  return (
    <g>
      <path
        d={d}
        fill="none"
        stroke="rgba(255, 255, 255, 0.09)"
        strokeWidth={3}
        strokeLinecap="round"
      />
      <path
        d={d}
        fill="none"
        stroke={accent}
        strokeOpacity={0.5}
        strokeWidth={1.5}
        strokeLinecap="round"
        className="ai-flow-line"
      />
      {!paused &&
        Array.from({ length: dots }).map((_, index) => {
          const begin = `-${((dur / dots) * index).toFixed(2)}s`;
          return (
            <g key={index}>
              <circle r={6.5} fill={accent} fillOpacity={0.16}>
                <animateMotion
                  dur={`${dur}s`}
                  begin={begin}
                  repeatCount="indefinite"
                  path={d}
                />
              </circle>
              <circle r={2.4} fill={accent}>
                <animateMotion
                  dur={`${dur}s`}
                  begin={begin}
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

function StageNode({
  stage,
  selected,
  paused,
  index,
  onSelect,
}: {
  stage: Stage;
  selected: boolean;
  paused: boolean;
  index: number;
  onSelect: (id: StageId) => void;
}) {
  const { x, y, accent, core } = stage;
  const rx = core ? 106 : 84;
  const ry = core ? 42 : 36;
  const thickness = core ? 16 : 14;
  const cardTop = y - 140;
  const cardBottom = y - 70;
  const platformTop = y - ry;
  const glyphScale = core ? 0.92 : 0.68;
  const select = () => onSelect(stage.id);

  return (
    <g
      role="button"
      tabIndex={0}
      aria-label={`Step ${stage.step}: ${stage.title} — ${stage.tagline}`}
      aria-pressed={selected}
      onClick={select}
      onKeyDown={(event) => {
        if (event.key === "Enter" || event.key === " ") {
          event.preventDefault();
          select();
        }
      }}
      className="ai-node cursor-pointer"
      style={{ opacity: selected ? 1 : 0.86, transition: "opacity 280ms ease" }}
    >
      <title>{`${stage.step} · ${stage.title} — ${stage.tagline}`}</title>

      {(selected || core) && (
        <ellipse
          cx={x}
          cy={y}
          rx={rx + 24}
          ry={ry + 15}
          fill="none"
          stroke={accent}
          strokeOpacity={selected ? 0.42 : 0.18}
          strokeWidth={1.1}
          strokeDasharray="5 8"
          className="ai-node-glow"
        />
      )}
      <ellipse
        cx={x}
        cy={y + 18}
        rx={rx + 18}
        ry={ry + 2}
        fill={accent}
        fillOpacity={selected ? 0.14 : 0.06}
      />
      <ellipse
        cx={x}
        cy={y + 8}
        rx={rx}
        ry={ry}
        fill={accent}
        fillOpacity={selected ? 0.16 : 0.09}
      />

      <path
        d={`M ${x - rx} ${y} L ${x} ${y + ry} L ${x} ${y + ry + thickness} L ${x - rx} ${y + thickness} Z`}
        fill={accent}
        fillOpacity={0.2}
      />
      <path
        d={`M ${x + rx} ${y} L ${x} ${y + ry} L ${x} ${y + ry + thickness} L ${x + rx} ${y + thickness} Z`}
        fill={accent}
        fillOpacity={0.11}
      />
      <path
        d={`M ${x} ${platformTop} L ${x + rx} ${y} L ${x} ${y + ry} L ${x - rx} ${y} Z`}
        fill={accent}
        fillOpacity={selected ? 0.26 : core ? 0.2 : 0.13}
        stroke={accent}
        strokeOpacity={selected ? 0.95 : 0.5}
        strokeWidth={selected ? 1.6 : 1}
      />
      <path
        d={`M ${x} ${platformTop + 10} L ${x + rx - 18} ${y} L ${x} ${y + ry - 10} L ${x - rx + 18} ${y} Z`}
        fill="none"
        stroke={accent}
        strokeOpacity={0.25}
        strokeWidth={0.8}
      />

      <circle
        cx={x}
        cy={y}
        r={core ? 10 : 7}
        fill="#06110c"
        stroke={accent}
        strokeOpacity={0.9}
        strokeWidth={1.1}
      />
      <g
        transform={`translate(${x} ${y}) scale(${glyphScale})`}
        fill="none"
        stroke={accent}
        strokeWidth={1.7}
        strokeLinecap="round"
        strokeLinejoin="round"
      >
        <StageGlyph id={stage.id} accent={accent} />
      </g>

      <line
        x1={x}
        y1={cardBottom}
        x2={x}
        y2={platformTop - 2}
        stroke={accent}
        strokeOpacity={0.3}
        strokeWidth={1.4}
        strokeDasharray="2 4"
      />
      {!paused && (
        <circle r={2.2} fill={accent}>
          <animateMotion
            dur="1.9s"
            begin={`-${(index * 0.37).toFixed(2)}s`}
            repeatCount="indefinite"
            path={`M ${x} ${cardBottom} L ${x} ${platformTop - 2}`}
          />
        </circle>
      )}

      <g
        style={{
          transform: selected ? "translateY(-6px)" : "translateY(0px)",
          transition: "transform 280ms cubic-bezier(0.22, 1, 0.36, 1)",
        }}
      >
        <rect
          x={x - 82}
          y={cardTop}
          width={164}
          height={70}
          rx={14}
          fill="#07130e"
          fillOpacity={selected ? 0.94 : 0.86}
          stroke={accent}
          strokeOpacity={selected ? 0.9 : 0.34}
          strokeWidth={selected ? 1.6 : 1}
          className="ai-node-card"
        />
        <rect
          x={x - 82}
          y={cardTop}
          width={164}
          height={70}
          rx={14}
          fill="url(#ai-pipe-sheen)"
          pointerEvents="none"
        />
        <rect
          x={x - 70}
          y={cardTop - 1.2}
          width={34}
          height={2.4}
          rx={1.2}
          fill={accent}
          fillOpacity={0.85}
        />
        <text
          x={x - 70}
          y={cardTop + 19}
          fill={accent}
          fillOpacity={0.8}
          fontSize={8}
          fontWeight={700}
          letterSpacing="1.4"
        >
          {stage.step}
        </text>
        <circle cx={x + 42} cy={cardTop + 15.6} r={2.1} fill={accent} className="ai-led" />
        <text
          x={x + 70}
          y={cardTop + 19}
          textAnchor="end"
          fill={accent}
          fillOpacity={0.8}
          fontSize={8}
          fontWeight={700}
          letterSpacing="1.2"
        >
          LIVE
        </text>
        <circle
          cx={x - 52}
          cy={cardTop + 38}
          r={15}
          fill={accent}
          fillOpacity={0.14}
          stroke={accent}
          strokeOpacity={0.42}
          strokeWidth={0.8}
        />
        <g
          transform={`translate(${x - 52} ${cardTop + 38}) scale(0.95)`}
          fill="none"
          stroke={accent}
          strokeWidth={1.55}
          strokeLinecap="round"
          strokeLinejoin="round"
        >
          <StageGlyph id={stage.id} accent={accent} />
        </g>
        <text x={x - 30} y={cardTop + 35} fill="#f1f8f3" fontSize={13} fontWeight={600}>
          {stage.title}
        </text>
        <text x={x - 30} y={cardTop + 50.5} fill="rgba(226, 241, 231, 0.56)" fontSize={9.2}>
          {stage.sub}
        </text>
      </g>
    </g>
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

function UsageBar({
  label,
  value,
  cap,
  color,
}: {
  label: string;
  value?: number;
  cap?: number;
  color: string;
}) {
  const hasData = value != null && cap != null;
  const pct = hasData && cap > 0 ? Math.min(100, Math.round((value / cap) * 100)) : 0;
  const tone = hasData && pct >= 100 ? "#fb7185" : hasData && pct >= 75 ? "#fbbf24" : color;
  const width = pct > 0 ? Math.max(pct, 3) : 0;

  return (
    <div>
      <div className="flex items-center justify-between text-[10px] leading-none">
        <span className="text-emerald-50/55">{label}</span>
        <span className="tabular-nums text-white/80">
          {hasData ? compactNumber(value) : "—"}
          <span className="text-white/30">/{hasData ? compactNumber(cap) : "—"}</span>
        </span>
      </div>
      <div className="mt-1.5 h-1.5 overflow-hidden rounded-full bg-white/[0.07]">
        <div
          className="h-full rounded-full transition-[width] duration-700"
          style={{
            width: `${width}%`,
            backgroundColor: tone,
            boxShadow: width > 0 ? `0 0 10px ${tone}55` : undefined,
          }}
        />
      </div>
    </div>
  );
}

function StageVisual({
  id,
  activeSources,
  totalSources,
  groqCalls,
  geminiCalls,
  ruleCalls,
  groqReady,
  geminiReady,
  avgLatency,
}: {
  id: StageId;
  activeSources: number;
  totalSources: number;
  groqCalls: number;
  geminiCalls: number;
  ruleCalls: number;
  groqReady: boolean | null;
  geminiReady: boolean | null;
  avgLatency: number | null;
}) {
  if (id === "signals") {
    const channels = [
      { label: "Guard", color: "#5eead4", Icon: Activity },
      { label: "Incidents", color: "#60a5fa", Icon: FileText },
      { label: "Admin", color: "#fbbf24", Icon: ShieldCheck },
      { label: "Autopilot", color: "#4ade80", Icon: Bot },
    ];
    return (
      <>
        {channels.map(({ label, color, Icon }) => (
          <span
            key={label}
            className="inline-flex h-6 items-center gap-1.5 rounded-md border border-white/[0.07] bg-white/[0.04] px-2 text-[10px] font-medium text-white/75"
          >
            <Icon className="h-3 w-3" style={{ color }} />
            {label}
          </span>
        ))}
      </>
    );
  }

  if (id === "context") {
    const masks = [
      { label: "IMEI", mask: "•••• 4821" },
      { label: "Phone", mask: "+880 •••• 88" },
      { label: "GPS", mask: "••.4, ••.7" },
    ];
    return (
      <>
        {masks.map((item) => (
          <span
            key={item.label}
            className="inline-flex h-6 items-center gap-1.5 rounded-md border border-white/[0.07] bg-white/[0.04] px-2 font-mono text-[9.5px] text-emerald-50/60"
          >
            <LockKeyhole className="h-2.5 w-2.5 text-[#60a5fa]" />
            {item.label} <span className="text-white/35">{item.mask}</span>
          </span>
        ))}
        <span className="inline-flex h-6 items-center gap-1 rounded-md border border-emerald-300/25 bg-emerald-400/10 px-2 text-[10px] font-medium text-emerald-200">
          <ShieldCheck className="h-3 w-3" /> 0 leaks
        </span>
      </>
    );
  }

  if (id === "rag") {
    const lanes = [
      { label: "BM25", width: 84, color: "#c084fc" },
      { label: "Vector", width: 68, color: "#a78bfa" },
      { label: "RRF", width: 92, color: "#e879f9" },
    ];
    return (
      <>
        {lanes.map((lane) => (
          <span
            key={lane.label}
            className="inline-flex h-6 items-center gap-1.5 rounded-md border border-white/[0.07] bg-white/[0.04] px-2"
          >
            <span className="text-[9px] font-medium text-white/55">{lane.label}</span>
            <span className="h-1 w-9 overflow-hidden rounded-full bg-white/[0.08]">
              <span
                className="block h-full rounded-full"
                style={{
                  width: `${lane.width}%`,
                  backgroundColor: lane.color,
                  boxShadow: `0 0 8px ${lane.color}88`,
                }}
              />
            </span>
          </span>
        ))}
        <span className="inline-flex h-6 items-center gap-1 rounded-md border border-violet-300/25 bg-violet-400/10 px-2 text-[10px] font-medium text-violet-200">
          <Database className="h-3 w-3" />
          {totalSources > 0 ? `${activeSources}/${totalSources} docs` : "verified KB"}
        </span>
      </>
    );
  }

  if (id === "router") {
    const chain = [
      { label: "Groq", color: "#4ade80", ready: groqReady, calls: groqCalls },
      { label: "Gemini", color: "#60a5fa", ready: geminiReady, calls: geminiCalls },
      { label: "Rules", color: "#fbbf24", ready: true as boolean | null, calls: ruleCalls },
    ];
    return (
      <>
        {chain.map((provider, index) => (
          <span key={provider.label} className="inline-flex items-center gap-1">
            <span
              className="inline-flex h-6 items-center gap-1.5 rounded-md border px-2 text-[10px] font-medium"
              style={{
                borderColor: `${provider.color}44`,
                backgroundColor: `${provider.color}14`,
                color:
                  provider.ready === false ? "rgba(230, 242, 234, 0.35)" : provider.color,
              }}
            >
              <span
                className={classNames(
                  "h-1.5 w-1.5 rounded-full",
                  provider.ready !== false && "ai-led"
                )}
                style={{
                  backgroundColor: provider.ready === false ? "#fb7185" : provider.color,
                  boxShadow: provider.ready === false ? undefined : `0 0 8px ${provider.color}`,
                  opacity: provider.ready === null ? 0.5 : 1,
                }}
              />
              {provider.label}
              <span className="tabular-nums text-white/40">{compactNumber(provider.calls)}</span>
            </span>
            {index < chain.length - 1 && <ChevronRight className="h-3 w-3 text-white/25" />}
          </span>
        ))}
        <span className="inline-flex h-6 items-center rounded-md border border-white/[0.07] bg-white/[0.04] px-2 text-[10px] text-emerald-50/60">
          {avgLatency != null ? `${avgLatency} ms avg` : "no telemetry"}
        </span>
      </>
    );
  }

  if (id === "trust") {
    const checks = [
      { label: "999", ok: true },
      { label: "gd.police.gov.bd", ok: true },
      { label: "invented helpline", ok: false },
    ];
    return (
      <>
        {checks.map((check) => (
          <span
            key={check.label}
            className={classNames(
              "inline-flex h-6 items-center gap-1 rounded-md border px-2 text-[10px] font-medium",
              check.ok
                ? "border-emerald-300/25 bg-emerald-400/10 text-emerald-200"
                : "border-rose-300/25 bg-rose-400/10 text-rose-200"
            )}
          >
            {check.ok ? (
              <CheckCircle2 className="h-3 w-3" />
            ) : (
              <ShieldAlert className="h-3 w-3" />
            )}
            {check.label}
          </span>
        ))}
      </>
    );
  }

  return (
    <>
      <span className="inline-flex h-6 items-center gap-1 rounded-md border border-rose-300/30 bg-rose-400/10 px-2 text-[10px] font-semibold uppercase tracking-[0.12em] text-rose-200">
        <FileText className="h-3 w-3" /> Draft only
      </span>
      <span className="inline-flex h-6 items-center gap-1 rounded-md border border-emerald-300/25 bg-emerald-400/10 px-2 text-[10px] font-medium text-emerald-200">
        <ShieldCheck className="h-3 w-3" /> Audited
      </span>
      <span className="inline-flex h-6 items-center gap-1 rounded-md border border-white/[0.07] bg-white/[0.04] px-2 text-[10px] font-medium text-white/70">
        Human decides
      </span>
    </>
  );
}

function StageDock({
  selectedId,
  onSelect,
  className,
}: {
  selectedId: StageId;
  onSelect: (id: StageId) => void;
  className?: string;
}) {
  return (
    <div className={className} role="group" aria-label="Pipeline steps">
      {STAGES.map((stage) => {
        const Icon = stage.icon;
        const active = stage.id === selectedId;
        return (
          <button
            key={stage.id}
            type="button"
            onClick={() => onSelect(stage.id)}
            aria-label={`Step ${stage.step}: ${stage.title}`}
            aria-pressed={active}
            title={`${stage.step} · ${stage.title}`}
            className={classNames(
              "grid h-7 w-7 place-items-center rounded-lg border transition",
              active
                ? ""
                : "border-white/[0.06] bg-white/[0.03] text-emerald-50/40 hover:bg-white/[0.07] hover:text-white/80"
            )}
            style={
              active
                ? {
                    backgroundColor: `${stage.accent}26`,
                    borderColor: `${stage.accent}80`,
                    color: stage.accent,
                    boxShadow: `0 0 18px -8px ${stage.accent}`,
                  }
                : undefined
            }
          >
            <Icon className="h-3.5 w-3.5" />
          </button>
        );
      })}
    </div>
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
  const [selectedId, setSelectedId] = useState<StageId>("router");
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
        return STAGES[(index + 1) % STAGES.length]?.id ?? "router";
      });
    }, 4200);
    return () => window.clearInterval(timer);
  }, [paused, auto]);

  const llm = monitoring?.llm_config;
  const stats = monitoring?.ai_stats;
  const interactions = monitoring?.recent_interactions ?? [];
  const usage = autopilotStatus?.usage;
  const autopilotArmed = autopilotStatus?.armed ?? false;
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
  const activeStage = STAGES[activeIndex] ?? STAGES[3];
  const ActiveIcon = activeStage.icon;

  const providers: Array<{
    key: string;
    label: string;
    color: string;
    ready: boolean | null;
    calls: number;
    detail: string;
  }> = [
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
      label: "KB",
      value: knowledge.length > 0 ? `${activeSources}/${knowledge.length}` : "—",
    },
  ];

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
      className={classNames(
        "relative isolate h-[calc(100dvh-112px)] w-full overflow-hidden rounded-2xl border border-white/[0.07] text-[#e6f2ea]",
        paused && "flow-paused"
      )}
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
            "radial-gradient(55% 55% at 52% 50%, rgba(52, 211, 153, 0.18), transparent 72%)",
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

      <svg
        viewBox="0 0 1200 600"
        preserveAspectRatio="xMidYMid meet"
        className="absolute inset-0 h-full w-full"
        role="group"
        aria-label="Live 3D map of the Guardian AI pipeline"
      >
        <defs>
          <linearGradient id="ai-pipe-sheen" x1="0" y1="0" x2="0" y2="1">
            <stop offset="0%" stopColor="#ffffff" stopOpacity={0.09} />
            <stop offset="45%" stopColor="#ffffff" stopOpacity={0.02} />
            <stop offset="100%" stopColor="#000000" stopOpacity={0.18} />
          </linearGradient>
        </defs>

        <g aria-hidden="true">
          {SHARDS.map((shard, index) => (
            <circle
              key={index}
              cx={shard.x}
              cy={shard.y}
              r={shard.r}
              fill="#a7f3d0"
              className="ai-shard"
              style={{
                animationDuration: `${shard.dur}s`,
                animationDelay: `${shard.delay}s`,
              }}
            />
          ))}
        </g>

        <g aria-hidden="true">
          <ellipse
            cx={650}
            cy={352}
            rx={165}
            ry={62}
            fill="none"
            stroke="rgba(134, 239, 172, 0.14)"
            strokeWidth={1}
            strokeDasharray="4 8"
          />
          <ellipse
            cx={650}
            cy={352}
            rx={132}
            ry={49}
            fill="none"
            stroke="rgba(134, 239, 172, 0.1)"
            strokeWidth={1}
          />
          {!paused &&
            providers.map((provider, index) => (
              <circle
                key={provider.key}
                r={2.6}
                fill={provider.color}
                opacity={provider.ready === false ? 0.3 : 0.85}
              >
                <animateMotion
                  dur="18s"
                  begin={`-${index * 6}s`}
                  repeatCount="indefinite"
                  path={ORBIT_PATH}
                />
              </circle>
            ))}
        </g>

        {INPUTS.map((input) => (
          <text
            key={input.label}
            x={input.labelX}
            y={input.labelY}
            fill={input.accent}
            fillOpacity={0.42}
            fontSize={7.5}
            fontWeight={600}
            letterSpacing="1.4"
          >
            {input.label}
          </text>
        ))}
        {INPUTS.map((input) => (
          <FlowEdge
            key={`flow-${input.label}`}
            d={input.d}
            accent={input.accent}
            paused={paused}
            dots={2}
            dur={2.9}
          />
        ))}
        {CONDUITS.map((edge, index) => (
          <FlowEdge
            key={`conduit-${index}`}
            d={edge.d}
            accent={edge.accent}
            paused={paused}
            dots={edge.dots}
            dur={edge.dur}
          />
        ))}
        {OUTPUTS.map((output) => (
          <text
            key={output.label}
            x={output.labelX}
            y={output.labelY}
            textAnchor="end"
            fill={output.accent}
            fillOpacity={0.42}
            fontSize={7.5}
            fontWeight={600}
            letterSpacing="1.4"
          >
            {output.label}
          </text>
        ))}
        {OUTPUTS.map((output) => (
          <FlowEdge
            key={`out-${output.label}`}
            d={output.d}
            accent={output.accent}
            paused={paused}
            dots={2}
            dur={2.8}
          />
        ))}

        {[...STAGES]
          .sort(
            (first, second) =>
              Number(first.id === selectedId) - Number(second.id === selectedId)
          )
          .map((stage) => (
            <StageNode
              key={stage.id}
              stage={stage}
              selected={stage.id === selectedId}
              paused={paused}
              index={STAGES.findIndex((item) => item.id === stage.id)}
              onSelect={selectStage}
            />
          ))}
      </svg>

      <div className="pointer-events-none absolute inset-x-0 top-0 z-20 flex items-center justify-between gap-2 p-3 md:p-4">
        <div className="pointer-events-auto flex min-w-0 items-center gap-2.5">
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
              The live brain behind Guardian
            </p>
          </div>
        </div>

        <div className="pointer-events-auto hidden items-center gap-3 rounded-full border border-white/[0.08] bg-black/30 px-3.5 py-1.5 backdrop-blur-md lg:flex">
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

        <div className="pointer-events-auto flex items-center gap-1.5">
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
                    backgroundColor: provider.ready === false ? "#fb7185" : provider.color,
                    boxShadow:
                      provider.ready === false ? undefined : `0 0 8px ${provider.color}`,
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
            {paused ? <Play className="h-3.5 w-3.5" /> : <Pause className="h-3.5 w-3.5" />}
          </button>
          <button
            type="button"
            onClick={() => void handleRefresh()}
            disabled={refreshing}
            aria-label="Refresh live data"
            title="Refresh live data"
            className="grid h-8 w-8 place-items-center rounded-lg border border-white/10 bg-black/35 text-emerald-50/80 backdrop-blur-md transition hover:border-emerald-300/30 hover:bg-emerald-400/10 hover:text-emerald-100 disabled:opacity-60"
          >
            <RefreshCw className={classNames("h-3.5 w-3.5", refreshing && "animate-spin")} />
          </button>
        </div>
      </div>

      <div className="pointer-events-none absolute inset-x-2 bottom-2 z-20 flex items-end gap-2 md:inset-x-3 md:bottom-3 md:gap-3">
        <aside className="ai-glass pointer-events-auto hidden w-[212px] shrink-0 rounded-2xl p-3 xl:block 2xl:w-[224px]">
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-1.5">
              <Bot className="h-3.5 w-3.5 text-emerald-300" />
              <span className="text-[10px] font-semibold uppercase tracking-[0.14em] text-white/80">
                Autopilot
              </span>
            </div>
            <div className="flex items-center gap-1">
              <span
                className={classNames(
                  "inline-flex items-center gap-1 rounded-full border px-1.5 py-0.5 text-[9px] font-semibold",
                  autopilotArmed
                    ? "border-emerald-300/25 bg-emerald-400/10 text-emerald-200"
                    : "border-white/[0.08] bg-white/[0.04] text-emerald-50/45"
                )}
              >
                <span
                  className={classNames(
                    "h-1.5 w-1.5 rounded-full",
                    autopilotArmed ? "ai-led bg-emerald-300" : "bg-emerald-50/30"
                  )}
                />
                {autopilotStatus ? (autopilotArmed ? "On duty" : "Standby") : "Offline"}
              </span>
              <PodLink label="Open AI autopilot" onClick={() => onNavigate("automation")} />
            </div>
          </div>
          <div className="mt-2 space-y-1.5">
            <UsageBar
              label="Calls"
              value={usage?.calls_today}
              cap={usage?.calls_cap}
              color="#4ade80"
            />
            <UsageBar
              label="Tokens"
              value={usage?.tokens_today}
              cap={usage?.tokens_cap}
              color="#60a5fa"
            />
            <UsageBar
              label="Actions / hr"
              value={usage?.actions_last_hour}
              cap={usage?.actions_cap}
              color="#fbbf24"
            />
          </div>
          <p className="mt-2 truncate text-[9.5px] text-emerald-50/40">
            {autopilotStatus?.last_tick_at
              ? `Last tick ${relativeTime(autopilotStatus.last_tick_at)}${
                  autopilotArmed && autopilotStatus.elapsed_seconds > 0
                    ? ` · ${formatDuration(autopilotStatus.elapsed_seconds)} on duty`
                    : ""
                }`
              : "Budget-capped · manually armed"}
          </p>
        </aside>

        <div className="ai-glass pointer-events-auto min-w-0 flex-1 rounded-2xl p-3 md:p-3.5">
          <div className="flex items-start gap-2.5">
            <span
              className="grid h-9 w-9 shrink-0 place-items-center rounded-xl border"
              style={{
                backgroundColor: `${activeStage.accent}1f`,
                borderColor: `${activeStage.accent}59`,
                color: activeStage.accent,
                boxShadow: `0 0 24px -8px ${activeStage.accent}`,
              }}
            >
              <ActiveIcon className="h-4 w-4" />
            </span>
            <div className="min-w-0 flex-1">
              <div className="flex items-baseline gap-1.5">
                <span
                  className="shrink-0 font-mono text-[9px] font-semibold tracking-[0.16em]"
                  style={{ color: activeStage.accent }}
                >
                  STEP {activeStage.step}/06
                </span>
                <h3 className="truncate text-[13px] font-semibold leading-tight text-white">
                  {activeStage.title}
                </h3>
              </div>
              <p
                className="mt-0.5 hidden truncate text-[10.5px] leading-tight text-emerald-50/45 sm:block"
                title={activeStage.tagline}
              >
                {activeStage.tagline}
              </p>
              <div className="mt-2 flex flex-wrap items-center gap-1.5">
                <StageVisual
                  id={activeStage.id}
                  activeSources={activeSources}
                  totalSources={knowledge.length}
                  groqCalls={groqCalls}
                  geminiCalls={geminiCalls}
                  ruleCalls={ruleCalls}
                  groqReady={llm ? llm.groq_configured : null}
                  geminiReady={llm ? llm.gemini_configured : null}
                  avgLatency={stats ? stats.avg_latency_ms : null}
                />
              </div>
            </div>
            <StageDock
              selectedId={activeStage.id}
              onSelect={selectStage}
              className="hidden shrink-0 items-center gap-1 sm:flex"
            />
          </div>
          <StageDock
            selectedId={activeStage.id}
            onSelect={selectStage}
            className="mt-2 flex items-center gap-1 sm:hidden"
          />
        </div>

        <aside className="ai-glass pointer-events-auto hidden w-[228px] shrink-0 rounded-2xl p-3 xl:block 2xl:w-[248px]">
          <div className="flex items-center justify-between gap-2">
            <div className="flex items-center gap-1.5">
              <span
                className={classNames(
                  "h-1.5 w-1.5 rounded-full bg-emerald-300",
                  !paused && "ai-led"
                )}
              />
              <span className="text-[10px] font-semibold uppercase tracking-[0.14em] text-white/80">
                Live hops
              </span>
            </div>
            <PodLink label="Open AI health" onClick={() => onNavigate("monitoring")} />
          </div>
          <div className="mt-2 h-[96px]">
            {interactions.length === 0 ? (
              <div className="flex h-full flex-col items-center justify-center gap-1 text-center">
                <Sparkles className="h-4 w-4 text-emerald-300/50" />
                <p className="text-[10px] leading-4 text-emerald-50/40">
                  Waiting for the first AI hop
                </p>
              </div>
            ) : (
              <div className="flex h-full flex-col justify-between">
                {interactions.slice(0, 4).map((item) => {
                  const ok = item.status === "success";
                  const color = ok ? providerColor(item.provider) : "#fb7185";
                  return (
                    <div
                      key={item.id}
                      title={`${humanize(item.feature)} · ${item.provider}/${item.model_name} · ${
                        item.latency_ms
                      } ms · ${compactNumber(
                        item.prompt_tokens + item.completion_tokens
                      )} tokens${item.used_fallback ? " · fallback" : ""} · ${relativeTime(
                        item.created_at
                      )}`}
                      className="flex h-[21px] items-center gap-2"
                    >
                      <span
                        className="h-1.5 w-1.5 shrink-0 rounded-full"
                        style={{ backgroundColor: color, boxShadow: `0 0 8px ${color}` }}
                      />
                      <span className="min-w-0 flex-1 truncate text-[10px] font-medium text-white/80">
                        {humanize(item.feature)}
                      </span>
                      {item.used_fallback && (
                        <span className="shrink-0 rounded border border-amber-300/25 bg-amber-400/10 px-1 text-[8px] font-semibold uppercase tracking-wide text-amber-200">
                          fb
                        </span>
                      )}
                      <span
                        className="shrink-0 text-[9px] font-semibold uppercase tracking-wide"
                        style={{ color }}
                      >
                        {providerShort(item.provider)}
                      </span>
                      <span className="w-[36px] shrink-0 text-right text-[10px] tabular-nums text-emerald-50/60">
                        {item.latency_ms}ms
                      </span>
                    </div>
                  );
                })}
              </div>
            )}
          </div>
        </aside>
      </div>
    </div>
  );
}
