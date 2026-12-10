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
  high: "bg-[#5F7562]/15 text-[#4E6351]",
  medium: "bg-[#B58A42]/15 text-[#8C6226]",
  low: "bg-[#B55858]/15 text-[#9E3B3B]",
};

const PRIORITY_STYLE: Record<string, string> = {
  critical: "bg-[#B55858]/15 text-[#9E3B3B]",
  high: "bg-[#B58A42]/15 text-[#8C6226]",
  medium: "bg-[#7A8569]/15 text-[#6A7058]",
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
            <span className="flex h-8 w-8 items-center justify-center rounded-xl bg-[#5F7562]/12 text-[#4E6351]">
              <Bot className="h-4 w-4" />
            </span>
            <div>
              <h2 className="text-base font-semibold text-[#1F2421]">Incident Agent / Response Dossier</h2>
              <p className="text-xs text-[#5F6862]">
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
                dossier.grounded ? "bg-[#7A8569]/15 text-[#6A7058]" : "bg-[#B58A42]/15 text-[#8C6226]"
              }`}
            >
              {dossier.grounded ? "grounded" : "evidence limited"}
            </span>
          )}
          {fixture && (
            <span className="rounded-full bg-[#B58A42]/15 px-2.5 py-1 text-[10px] font-semibold text-[#8C6226]">
              Saved demo dossier
            </span>
          )}
          {dossier?.used_fallback && (
            <span className="flex items-center gap-1 rounded-full bg-[#A78BFA]/15 px-2.5 py-1 text-[10px] font-semibold text-[#6A7058]">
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
          className="min-w-0 flex-1 rounded-xl border border-[#1F2421]/[0.08] bg-white/75 px-3 py-2.5 text-sm"
        />
        <button
          type="button"
          onClick={buildDossier}
          disabled={loading}
          className="flex items-center justify-center gap-2 rounded-xl bg-[#5F7562] px-4 py-2.5 text-sm font-semibold text-[#FAFBF9] disabled:cursor-not-allowed disabled:opacity-50"
        >
          {loading ? <RefreshCw className="h-4 w-4 animate-spin" /> : <Sparkles className="h-4 w-4" />}
          {loading ? "Building dossier..." : dossier ? "Rebuild dossier" : "Build response dossier"}
        </button>
      </div>

      {error && <p className="mt-3 text-xs text-[#9E3B3B]">{error}</p>}
      {notice && <p className="mt-3 text-xs text-[#5F6862]">{notice}</p>}

      {!dossier && !loading && (
        <div className="mt-5 rounded-xl border border-dashed border-[#1F2421]/[0.09] bg-white/75 p-6 text-center">
          <Bot className="mx-auto h-6 w-6 text-[#78817B]" />
          <p className="mt-2 text-sm font-medium text-[#2C322E]">No dossier built yet</p>
          <p className="mx-auto mt-1 max-w-xl text-xs text-[#78817B]">
            The agent reads this incident, verified Bangladesh procedures, Guard telemetry, and the existing draft. It never
            takes an external action without confirmation.
          </p>
        </div>
      )}

      {dossier && (
        <div className="mt-5 space-y-4">
          <div className="rounded-xl border border-[#5F7562]/25 bg-[#5F7562]/[0.04] p-4">
            <div className="flex items-center gap-2 text-[10px] font-semibold uppercase tracking-[0.14em] text-[#4E6351]">
              <ShieldCheck className="h-3.5 w-3.5" /> Operational summary
            </div>
            <p className="mt-2 text-sm leading-6 text-[#2C322E]">{dossier.summary}</p>
            <p className="mt-2 text-[10px] text-[#78817B]">
              Generated {formatDate(dossier.generated_at)} · {dossier.provider_used}/{dossier.model_used}
            </p>
            {verification && <TrustVerification verification={verification} className="mt-3" />}
          </div>

          <div className="grid gap-4 lg:grid-cols-3">
            <div className="panel-soft p-4">
              <div className="flex items-center justify-between gap-2">
                <span className="flex items-center gap-2 text-xs font-semibold text-[#6A7058]">
                  <Gauge className="h-4 w-4" /> GD readiness
                </span>
                <span className="text-lg font-semibold text-[#1F2421]">{dossier.readiness.score}/100</span>
              </div>
              <div className="mt-3 h-1.5 overflow-hidden rounded-full bg-[#1F2421]/[0.06]">
                <div
                  className="h-full rounded-full bg-[#5F7562]"
                  style={{ width: `${Math.max(0, Math.min(100, dossier.readiness.score))}%` }}
                />
              </div>
              <p className="mt-2 text-[10px] uppercase tracking-[0.12em] text-[#78817B]">{dossier.readiness.level} readiness</p>
              <ul className="mt-3 space-y-1 text-[11px] text-[#2C322E]">
                {dossier.readiness.observed.slice(0, 4).map((signal) => (
                  <li key={signal} className="flex gap-2">
                    <Check className="mt-0.5 h-3 w-3 shrink-0 text-[#4E6351]" />
                    <span>{signal}</span>
                  </li>
                ))}
              </ul>
            </div>

            <div className="panel-soft p-4">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#8C6226]">
                <AlertTriangle className="h-4 w-4" /> Missing information
              </div>
              {dossier.missing_info.length === 0 ? (
                <p className="mt-3 text-xs text-[#5F6862]">Core fields are present. Verify NID and purchase invoice before filing.</p>
              ) : (
                <ul className="mt-3 space-y-1.5 text-[11px] text-[#2C322E]">
                  {dossier.missing_info.slice(0, 6).map((item) => (
                    <li key={item} className="flex gap-2">
                      <span className="mt-1.5 h-1 w-1 shrink-0 rounded-full bg-[#B58A42]" />
                      <span>{item}</span>
                    </li>
                  ))}
                </ul>
              )}
            </div>

            <div className="panel-soft p-4">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#6A7058]">
                <MapPin className="h-4 w-4" /> Guard context
              </div>
              {dossier.guard_context ? (
                <div className="mt-3 space-y-2 text-[11px] text-[#2C322E]">
                  <p className="font-medium text-[#1F2421]">{dossier.guard_context.label}</p>
                  <div className="grid grid-cols-2 gap-2 text-[10px]">
                    <span className={dossier.guard_context.armed ? "text-[#4E6351]" : "text-[#78817B]"}>
                      {dossier.guard_context.armed ? "Armed" : "Not armed"}
                    </span>
                    <span className={dossier.guard_context.lockdown_active ? "text-[#9E3B3B]" : "text-[#78817B]"}>
                      {dossier.guard_context.lockdown_active ? "Lockdown active" : "No lockdown"}
                    </span>
                    <span>SIM: {dossier.guard_context.sim_state || "unknown"}</span>
                    <span>Battery: {dossier.guard_context.battery_percent ?? "unknown"}%</span>
                    <span>Location: {dossier.guard_context.location_sharing ? "sharing" : "hidden"}</span>
                    <span>Freshness: {formatAge(dossier.guard_context.location_age_seconds)}</span>
                  </div>
                  {dossier.guard_context.latest_events.slice(0, 3).map((event) => (
                    <p key={`${event.event_type}-${event.occurred_at}`} className="text-[10px] text-[#5F6862]">
                      {event.severity} · {event.note}
                    </p>
                  ))}
                </div>
              ) : (
                <p className="mt-3 text-xs text-[#5F6862]">No Guard device telemetry was included for this incident.</p>
              )}
            </div>
          </div>

          <div className="grid gap-4 lg:grid-cols-2">
            <div className="panel-soft p-4">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#4E6351]">
                <ListChecks className="h-4 w-4" /> Next safe actions
              </div>
              <div className="mt-3 space-y-2">
                {dossier.next_actions.map((action) => (
                  <div key={action.key} className="rounded-lg border border-[#1F2421]/[0.08] bg-white/75 p-3">
                    <div className="flex flex-wrap items-center justify-between gap-2">
                      <span className="text-xs font-medium text-[#1F2421]">{action.title}</span>
                      <span className={`rounded-full px-2 py-0.5 text-[9px] font-semibold uppercase ${PRIORITY_STYLE[action.priority]}`}>
                        {action.priority}
                      </span>
                    </div>
                    <p className="mt-1 text-[10px] text-[#5F6862]">{action.detail}</p>
                    <p className="mt-1 text-[9px] text-[#78817B]">
                      {action.timeframe}
                      {action.completed ? " · completed" : ""}
                      {action.requires_confirmation ? " · requires confirmation" : ""}
                    </p>
                  </div>
                ))}
              </div>
            </div>

            <div className="panel-soft p-4">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#6A7058]">
                <Clock3 className="h-4 w-4" /> Confirmed timeline
              </div>
              {dossier.timeline.length === 0 ? (
                <p className="mt-3 text-xs text-[#5F6862]">No timeline events recorded yet.</p>
              ) : (
                <ol className="mt-3 max-h-80 space-y-2 overflow-auto pr-1">
                  {dossier.timeline.map((event, index) => (
                    <li key={`${event.event_type}-${index}`} className="border-l border-[#7A8569]/30 pl-3">
                      <p className="text-[10px] text-[#78817B]">
                        {formatDate(event.timestamp)} · {event.actor_role}
                      </p>
                      <p className="text-[11px] font-medium text-[#2C322E]">{event.event_type.replace(/_/g, " ")}</p>
                      <p className="text-[10px] text-[#5F6862]">{event.note}</p>
                    </li>
                  ))}
                </ol>
              )}
            </div>
          </div>

          <div className="grid gap-4 lg:grid-cols-2">
            <div className="panel-soft p-4">
              <div className="flex items-center justify-between gap-2">
                <span className="flex items-center gap-2 text-xs font-semibold text-[#8C6226]">
                  <FileText className="h-4 w-4" /> Draft GD preview
                </span>
                <span className="rounded-full bg-[#B58A42]/15 px-2 py-0.5 text-[9px] font-semibold text-[#8C6226]">
                  DRAFT ONLY
                </span>
              </div>
              <pre className="mt-3 max-h-80 overflow-auto whitespace-pre-wrap rounded-lg bg-white/75 p-3 text-[10px] leading-5 text-[#2C322E]">
                {dossier.draft}
              </pre>
            </div>

            <div className="panel-soft p-4">
              <div className="flex items-center gap-2 text-xs font-semibold text-[#6A7058]">
                <Database className="h-4 w-4" /> Verified citations
              </div>
              {dossier.citations.length === 0 ? (
                <p className="mt-3 text-xs text-[#5F6862]">No verified source was retrieved; treat procedural claims as uncertain.</p>
              ) : (
                <ul className="mt-3 space-y-2">
                  {dossier.citations.map((citation) => (
                    <li key={citation.doc_id} className="rounded-lg border border-[#1F2421]/[0.08] bg-white/75 p-3">
                      <a
                        href={citation.source_url}
                        target="_blank"
                        rel="noreferrer"
                        className="flex items-start gap-1 text-[11px] font-medium text-[#4E6351] hover:underline"
                      >
                        {citation.title}
                        <ExternalLink className="mt-0.5 h-3 w-3 shrink-0" />
                      </a>
                      <p className="mt-1 text-[10px] text-[#5F6862]">
                        {citation.publisher} · verified {citation.last_verified}
                      </p>
                      <p className="mt-1 line-clamp-2 text-[10px] text-[#78817B]">{citation.excerpt}</p>
                    </li>
                  ))}
                </ul>
              )}
            </div>
          </div>

          <div className="panel-soft p-4">
            <div className="flex items-center gap-2 text-xs font-semibold text-[#5F6862]">
              <Sparkles className="h-4 w-4" /> Agent tool trace
            </div>
            <div className="mt-3 grid gap-2 sm:grid-cols-2 lg:grid-cols-4">
              {dossier.tool_trace.map((trace) => (
                <div key={trace.tool} className="rounded-lg bg-white/75 p-2.5">
                  <p className="text-[10px] font-semibold text-[#2C322E]">{trace.tool.replace(/_/g, " ")}</p>
                  <p className="text-[9px] uppercase tracking-[0.08em] text-[#78817B]">{trace.status.replace(/_/g, " ")}</p>
                  {trace.detail && <p className="mt-1 text-[9px] text-[#5F6862]">{trace.detail}</p>}
                </div>
              ))}
            </div>
          </div>

          <div className="flex flex-wrap items-center justify-between gap-3 border-t border-[#1F2421]/[0.08] pt-4">
            <p className="max-w-2xl text-[10px] text-[#78817B]">{dossier.disclaimer}</p>
            <div className="flex flex-wrap gap-2">
              <button
                type="button"
                onClick={copyDossier}
                className="btn-ghost flex items-center gap-1.5 px-3 py-1.5 text-[11px] text-[#4E6351]"
              >
                {copied ? <CheckCircle2 className="h-3.5 w-3.5" /> : <Copy className="h-3.5 w-3.5" />}
                {copied ? "Copied" : "Copy dossier"}
              </button>
              <button
                type="button"
                onClick={() => onOpenCaseFile(dossier.incident_id)}
                className="flex items-center gap-1.5 rounded-lg border border-[#5F7562]/40 bg-[#5F7562]/12 px-3 py-1.5 text-[11px] font-medium text-[#4E6351] hover:bg-[#5F7562]/20"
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
