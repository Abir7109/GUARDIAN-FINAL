"use client";

import React, { useEffect, useState } from "react";
import {
  AlertTriangle,
  Bot,
  Check,
  CheckCircle2,
  Clock3,
  Copy,
  Database,
  ExternalLink,
  FileText,
  Gauge,
  ListChecks,
  MapPin,
  RefreshCw,
  ShieldCheck,
  Sparkles,
  WifiOff,
} from "lucide-react";
import {
  apiFetch,
  verifyClaims,
  type ClaimVerificationResponse,
  type IncidentAgentResponse,
} from "@/lib/api";
import TrustVerification from "@/components/TrustVerification";
import { buildDemoIncidentDossier } from "@/lib/demoFixtures";

type Props = {
  incidentId: string;
  token: string;
  onOpenCaseFile: (incidentId: string) => void;
};

const CONFIDENCE_STYLE: Record<string, string> = {
  high: "bg-[#34D399]/15 text-[#34D399]",
  medium: "bg-[#FBBF24]/15 text-[#FBBF24]",
  low: "bg-[#FB7185]/15 text-[#FB7185]",
};

const PRIORITY_STYLE: Record<string, string> = {
  critical: "bg-[#FB7185]/15 text-[#FB7185]",
  high: "bg-[#FBBF24]/15 text-[#FBBF24]",
  medium: "bg-[#22D3EE]/15 text-[#22D3EE]",
};

function formatAge(seconds?: number): string {
  if (seconds === undefined || seconds === null) return "unknown";
  if (seconds < 60) return `${seconds}s ago`;
  if (seconds < 3600) return `${Math.round(seconds / 60)}m ago`;
  return `${Math.round(seconds / 3600)}h ago`;
}

function formatDate(value?: string): string {
  if (!value) return "unknown";
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return value;
  return date.toLocaleString();
}

export default function IncidentAgentDossier({ incidentId, token, onOpenCaseFile }: Props) {
  const [dossier, setDossier] = useState<IncidentAgentResponse | null>(null);
  const [query, setQuery] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [copied, setCopied] = useState(false);
  const [verification, setVerification] = useState<ClaimVerificationResponse | null>(null);
  const [fixture, setFixture] = useState(false);

  useEffect(() => {
    setDossier(null);
    setQuery("");
    setLoading(false);
    setError("");
    setNotice("");
    setCopied(false);
    setVerification(null);
    setFixture(false);
  }, [incidentId]);

  async function buildDossier() {
    if (!incidentId || loading) return;
    setLoading(true);
    setError("");
    setNotice("");
    setCopied(false);
    setVerification(null);
    try {
      const res = await apiFetch<IncidentAgentResponse>(
        "/ai/incident-agent",
        {
          method: "POST",
          body: JSON.stringify({
            incident_id: incidentId,
            query: query.trim() || undefined,
            language: "auto",
            include_guard_context: true,
          }),
        },
        token
      );
      setDossier(res);
      setFixture(false);
      const textToVerify = [
        res.summary,
        res.draft,
        ...res.next_actions.map((action) => `${action.title}. ${action.detail}`),
      ]
        .filter(Boolean)
        .join("\n\n")
        .slice(0, 20000);
      try {
        setVerification(await verifyClaims(textToVerify, token));
      } catch {
        setVerification(null);
      }
      setNotice(
        res.used_fallback
          ? "Dossier built with the deterministic fallback; no live LLM key was used."
          : `Dossier built with ${res.provider_used}/${res.model_used}.`
      );
    } catch (err) {
      setDossier(buildDemoIncidentDossier(incidentId));
      setFixture(true);
      setVerification(null);
      setNotice(
        `${
          err instanceof Error ? err.message : "The backend is unavailable"
        } — showing a saved demo dossier. This is not a live model response.`
      );
    } finally {
      setLoading(false);
    }
  }

  async function copyDossier() {
    if (!dossier) return;
    const lines = [
      "GUARDIAN AI - INCIDENT AGENT RESPONSE DOSSIER",
      ...(fixture
        ? ["SAVED DEMO FIXTURE - not a live model response; backend was unreachable."]
        : []),
      `Incident: ${dossier.incident_id}`,
      `Generated: ${formatDate(dossier.generated_at)}`,
      `Confidence: ${dossier.confidence}`,
      `Summary: ${dossier.summary}`,
      `Readiness: ${dossier.readiness.score}/100 (${dossier.readiness.level})`,
      `Missing information: ${dossier.missing_info.join("; ") || "None"}`,
      `Next actions:\n${dossier.next_actions
        .map(
          (action) =>
            `- [${action.priority}] ${action.title} (${action.timeframe})${action.completed ? " [done]" : ""}\n  ${action.detail}`
        )
        .join("\n")}`,
      `Draft:\n${dossier.draft}`,
      `Citations:\n${dossier.citations
        .map((citation) => `- ${citation.title} | ${citation.publisher} | ${citation.source_url}`)
        .join("\n")}`,
      `Disclaimer: ${dossier.disclaimer}`,
    ];
    try {
      await navigator.clipboard.writeText(lines.join("\n\n"));
      setCopied(true);
      setNotice("Dossier copied to clipboard.");
    } catch {
      setError("Clipboard unavailable. Use Open case file or select the draft text manually.");
    }
  }

  return (
    <section className="panel p-5">
      <div className="flex flex-wrap items-start justify-between gap-3">
        <div>
          <div className="flex items-center gap-2">
            <span className="flex h-8 w-8 items-center justify-center rounded-xl bg-[#34D399]/10 text-[#34D399]">
              <Bot className="h-4 w-4" />
            </span>
            <div>
              <h2 className="text-base font-semibold text-[#F8FAFC]">Incident Agent / Response Dossier</h2>
              <p className="text-xs text-[#94A3B8]">
                One action assembles timeline, readiness, missing info, safe actions, draft GD, citations, and a tool trace.
              </p>
            </div>
          </div>
        </div>
        <div className="flex flex-wrap items-center gap-2">
          {dossier && (
            <span className={`rounded-full px-2.5 py-1 text-[10px] font-semibold uppercase ${CONFIDENCE_STYLE[dossier.confidence]}`}>
              {dossier.confidence} confidence
            </span>
          )}
          {dossier && (
            <span
              className={`rounded-full px-2.5 py-1 text-[10px] font-semibold ${
                dossier.grounded ? "bg-[#22D3EE]/15 text-[#22D3EE]" : "bg-[#FBBF24]/15 text-[#FBBF24]"
              }`}
            >
              {dossier.grounded ? "grounded" : "evidence limited"}
            </span>
          )}
          {fixture && (
            <span className="rounded-full bg-[#FBBF24]/15 px-2.5 py-1 text-[10px] font-semibold text-[#FBBF24]">
              Saved demo dossier
            </span>
          )}
          {dossier?.used_fallback && (
            <span className="flex items-center gap-1 rounded-full bg-[#A78BFA]/15 px-2.5 py-1 text-[10px] font-semibold text-[#A78BFA]">
              <WifiOff className="h-3 w-3" /> fallback
            </span>
          )}
        </div>
      </div>

      <div className="mt-4 flex flex-col gap-2 sm:flex-row">
        <input
          value={query}
          onChange={(event) => setQuery(event.target.value)}
          placeholder="Optional follow-up, e.g. what should I do first?"
          className="min-w-0 flex-1 rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-2.5 text-sm"
        />
        <button
          type="button"
          onClick={buildDossier}
          disabled={loading}
          className="flex items-center justify-center gap-2 rounded-xl bg-[#34D399] px-4 py-2.5 text-sm font-semibold text-[#04110D] disabled:cursor-not-allowed disabled:opacity-50"
        >
          {loading ? <RefreshCw className="h-4 w-4 animate-spin" /> : <Sparkles className="h-4 w-4" />}
          {loading ? "Building dossier..." : dossier ? "Rebuild dossier" : "Build response dossier"}
        </button>
      </div>

      {error && <p className="mt-3 text-xs text-[#FB7185]">{error}</p>}
      {notice && <p className="mt-3 text-xs text-[#94A3B8]">{notice}</p>}

      {!dossier && !loading && (
        <div className="mt-5 rounded-xl border border-dashed border-white/[0.08] bg-[#0B1220] p-6 text-center">
          <Bot className="mx-auto h-6 w-6 text-[#64748B]" />
          <p className="mt-2 text-sm font-medium text-[#CBD5E1]">No dossier built yet</p>
          <p className="mx-auto mt-1 max-w-xl text-xs text-[#64748B]">
            The agent reads this incident, verified Bangladesh procedures, Guard telemetry, and the existing draft. It never
            takes an external action without confirmation.
          </p>
        </div>
      )}

      {dossier && (
        <div className="mt-5 space-y-4">
          <div className="rounded-xl border border-[#34D399]/20 bg-[#34D399]/[0.04] p-4">
            <div className="flex items-center gap-2 text-[10px] font-semibold uppercase tracking-[0.14em] text-[#34D399]">
              <ShieldCheck className="h-3.5 w-3.5" /> Operational summary
            </div>
            <p className="mt-2 text-sm leading-6 text-[#E2E8F0]">{dossier.summary}</p>
            <p className="mt-2 text-[10px] text-[#64748B]">
              Generated {formatDate(dossier.generated_at)} · {dossier.provider_used}/{dossier.model_used}
            </p>
            {verification && <TrustVerification verification={verification} className="mt-3" />}
          </div>

          <div className="grid gap-4 lg:grid-cols-3">
            <div className="panel-soft p-4">
              <div className="flex items-center justify-between gap-2">
                <span className="flex items-center gap-2 text-xs font-semibold text-[#22D3EE]">
                  <Gauge className="h-4 w-4" /> GD readiness
                </span>
                <span className="text-lg font-semibold text-[#F8FAFC]">{dossier.readiness.score}/100</span>
              </div>
              <div className="mt-3 h-1.5 overflow-hidden rounded-full bg-white/[0.06]">
                <div
                  className="h-full rounded-full bg-gradient-to-r from-[#34D399] to-[#22D3EE]"
                  style={{ width: `${Math.max(0, Math.min(100, dossier.readiness.score))}%` }}
                />
              </div>
              <p className="mt-2 text-[10px] uppercase tracking-[0.12em] text-[#64748B]">{dossier.readiness.level} readiness</p>
              <ul className="mt-3 space-y-1 text-[11px] text-[#CBD5E1]">
                {dossier.readiness.observed.slice(0, 4).map((signal) => (
                  <li key={signal} className="flex gap-2">
                    <Check className="mt-0.5 h-3 w-3 shrink-0 text-[#34D399]" />
                    <span>{signal}</span>
                  </li>
                ))}
              </ul>
            </div>

            <div className="panel-soft p-4">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#FBBF24]">
                <AlertTriangle className="h-4 w-4" /> Missing information
              </div>
              {dossier.missing_info.length === 0 ? (
                <p className="mt-3 text-xs text-[#94A3B8]">Core fields are present. Verify NID and purchase invoice before filing.</p>
              ) : (
                <ul className="mt-3 space-y-1.5 text-[11px] text-[#CBD5E1]">
                  {dossier.missing_info.slice(0, 6).map((item) => (
                    <li key={item} className="flex gap-2">
                      <span className="mt-1.5 h-1 w-1 shrink-0 rounded-full bg-[#FBBF24]" />
                      <span>{item}</span>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            <div className="panel-soft p-4">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#A78BFA]">
                <MapPin className="h-4 w-4" /> Guard context
              </div>
              {dossier.guard_context ? (
                <div className="mt-3 space-y-2 text-[11px] text-[#CBD5E1]">
                  <p className="font-medium text-[#F8FAFC]">{dossier.guard_context.label}</p>
                  <div className="grid grid-cols-2 gap-2 text-[10px]">
                    <span className={dossier.guard_context.armed ? "text-[#34D399]" : "text-[#64748B]"}>
                      {dossier.guard_context.armed ? "Armed" : "Not armed"}
                    </span>
                    <span className={dossier.guard_context.lockdown_active ? "text-[#FB7185]" : "text-[#64748B]"}>
                      {dossier.guard_context.lockdown_active ? "Lockdown active" : "No lockdown"}
                    </span>
                    <span>SIM: {dossier.guard_context.sim_state || "unknown"}</span>
                    <span>Battery: {dossier.guard_context.battery_percent ?? "unknown"}%</span>
                    <span>Location: {dossier.guard_context.location_sharing ? "sharing" : "hidden"}</span>
                    <span>Freshness: {formatAge(dossier.guard_context.location_age_seconds)}</span>
                  </div>
                  {dossier.guard_context.latest_events.slice(0, 3).map((event) => (
                    <p key={`${event.event_type}-${event.occurred_at}`} className="text-[10px] text-[#94A3B8]">
                      {event.severity} · {event.note}
                    </p>
                  ))}
                </div>
              ) : (
                <p className="mt-3 text-xs text-[#94A3B8]">No Guard device telemetry was included for this incident.</p>
              )}
            </div>
          </div>

          <div className="grid gap-4 lg:grid-cols-2">
            <div className="panel-soft p-4">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#34D399]">
                <ListChecks className="h-4 w-4" /> Next safe actions
              </div>
              <div className="mt-3 space-y-2">
                {dossier.next_actions.map((action) => (
                  <div key={action.key} className="rounded-lg border border-white/[0.06] bg-[#0B1220] p-3">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="text-xs font-medium text-[#F8FAFC]">{action.title}</span>
                      <span className={`rounded-full px-2 py-0.5 text-[9px] font-semibold uppercase ${PRIORITY_STYLE[action.priority]}`}>
                        {action.priority}
                      </span>
                    </div>
                    <p className="mt-1 text-[10px] text-[#94A3B8]">{action.detail}</p>
                    <p className="mt-1 text-[9px] text-[#64748B]">
                      {action.timeframe}
                      {action.completed ? " · completed" : ""}
                      {action.requires_confirmation ? " · requires confirmation" : ""}
                    </p>
                  </div>
                ))}
              </div>
            </div>

            <div className="panel-soft p-4">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#22D3EE]">
                <Clock3 className="h-4 w-4" /> Confirmed timeline
              </div>
              {dossier.timeline.length === 0 ? (
                <p className="mt-3 text-xs text-[#94A3B8]">No timeline events recorded yet.</p>
              ) : (
                <ol className="mt-3 max-h-80 space-y-2 overflow-auto pr-1">
                  {dossier.timeline.map((event, index) => (
                    <li key={`${event.event_type}-${index}`} className="border-l border-[#22D3EE]/30 pl-3">
                      <p className="text-[10px] text-[#64748B]">
                        {formatDate(event.timestamp)} · {event.actor_role}
                      </p>
                      <p className="text-[11px] font-medium text-[#CBD5E1]">{event.event_type.replace(/_/g, " ")}</p>
                      <p className="text-[10px] text-[#94A3B8]">{event.note}</p>
                    </li>
                  ))}
                </ol>
              )}
            </div>
          </div>

          <div className="grid gap-4 lg:grid-cols-2">
            <div className="panel-soft p-4">
              <div className="flex items-center justify-between gap-2">
                <span className="flex items-center gap-2 text-xs font-semibold text-[#FBBF24]">
                  <FileText className="h-4 w-4" /> Draft GD preview
                </span>
                <span className="rounded-full bg-[#FBBF24]/15 px-2 py-0.5 text-[9px] font-semibold text-[#FBBF24]">
                  DRAFT ONLY
                </span>
              </div>
              <pre className="mt-3 max-h-80 overflow-auto whitespace-pre-wrap rounded-lg bg-[#0B1220] p-3 text-[10px] leading-5 text-[#CBD5E1]">
                {dossier.draft}
              </pre>
            </div>

            <div className="panel-soft p-4">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#A78BFA]">
                <Database className="h-4 w-4" /> Verified citations
              </div>
              {dossier.citations.length === 0 ? (
                <p className="mt-3 text-xs text-[#94A3B8]">No verified source was retrieved; treat procedural claims as uncertain.</p>
              ) : (
                <ul className="mt-3 space-y-2">
                  {dossier.citations.map((citation) => (
                    <li key={citation.doc_id} className="rounded-lg border border-white/[0.06] bg-[#0B1220] p-3">
                      <a
                        href={citation.source_url}
                        target="_blank"
                        rel="noreferrer"
                        className="flex items-start gap-1 text-[11px] font-medium text-[#A5F3FC] hover:underline"
                      >
                        {citation.title}
                        <ExternalLink className="mt-0.5 h-3 w-3 shrink-0" />
                      </a>
                      <p className="mt-1 text-[10px] text-[#94A3B8]">
                        {citation.publisher} · verified {citation.last_verified}
                      </p>
                      <p className="mt-1 line-clamp-2 text-[10px] text-[#64748B]">{citation.excerpt}</p>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </div>

          <div className="panel-soft p-4">
            <div className="flex items-center gap-2 text-xs font-semibold text-[#94A3B8]">
              <Sparkles className="h-4 w-4" /> Agent tool trace
            </div>
            <div className="mt-3 grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
              {dossier.tool_trace.map((trace) => (
                <div key={trace.tool} className="rounded-lg bg-[#0B1220] p-2.5">
                  <p className="text-[10px] font-semibold text-[#CBD5E1]">{trace.tool.replace(/_/g, " ")}</p>
                  <p className="text-[9px] uppercase tracking-[0.08em] text-[#64748B]">{trace.status.replace(/_/g, " ")}</p>
                  {trace.detail && <p className="mt-1 text-[9px] text-[#94A3B8]">{trace.detail}</p>}
                </div>
              ))}
            </div>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3 border-t border-white/[0.06] pt-4">
            <p className="max-w-2xl text-[10px] text-[#64748B]">{dossier.disclaimer}</p>
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={copyDossier}
                className="btn-ghost flex items-center gap-1.5 px-3 py-1.5 text-[11px] text-[#A5F3FC]"
              >
                {copied ? <CheckCircle2 className="h-3.5 w-3.5" /> : <Copy className="h-3.5 w-3.5" />}
                {copied ? "Copied" : "Copy dossier"}
              </button>
              <button
                type="button"
                onClick={() => onOpenCaseFile(dossier.incident_id)}
                className="flex items-center gap-1.5 rounded-lg border border-[#34D399]/40 bg-[#34D399]/10 px-3 py-1.5 text-[11px] font-medium text-[#34D399] hover:bg-[#34D399]/20"
              >
                <FileText className="h-3.5 w-3.5" /> Open case file
              </button>
            </div>
          </div>
        </div>
      )}
    </section>
  );
}
