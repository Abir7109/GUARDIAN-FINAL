"use client";

import React, { useEffect, useState } from "react";
import {
  AlertTriangle,
  Bot,
  CheckCircle2,
  ClipboardCopy,
  ExternalLink,
  FileText,
  Gauge,
  ListChecks,
  MapPin,
  ShieldCheck,
  Sparkles,
  WifiOff,
} from "lucide-react";
import { apiFetch, verifyClaims } from "@/lib/api";
import type { ClaimVerificationResponse, IncidentAgentResponse } from "@/lib/api";
import { classNames, formatDateTime, humanize, relativeTime, severityTone } from "@/lib/admin-ui";
import { Badge, EmptyState, Progress, Spinner } from "@/components/admin/ui";
import TrustVerification from "@/components/TrustVerification";

export default function IncidentDossier({
  incidentId,
  token,
  onOpenCaseFile,
}: {
  incidentId: string;
  token: string;
  onOpenCaseFile: (incidentId: string) => void;
}) {
  const [dossier, setDossier] = useState<IncidentAgentResponse | null>(null);
  const [verification, setVerification] = useState<ClaimVerificationResponse | null>(null);
  const [query, setQuery] = useState("");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    setDossier(null);
    setVerification(null);
    setQuery("");
    setError("");
    setNotice("");
    setCopied(false);
  }, [incidentId]);

  const build = async () => {
    if (!incidentId || loading) return;
    setLoading(true);
    setError("");
    setNotice("");
    setCopied(false);
    try {
      const response = await apiFetch<IncidentAgentResponse>(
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
      setDossier(response);
      const text = [response.summary, response.draft, ...response.next_actions.map((action) => `${action.title}. ${action.detail}`)]
        .filter(Boolean)
        .join("\n\n")
        .slice(0, 20000);
      try {
        setVerification(await verifyClaims(text, token));
      } catch {
        setVerification(null);
      }
      setNotice(
        response.used_fallback
          ? `Dossier built with the deterministic fallback (${response.provider_used}). No demo content.`
          : `Dossier built with ${response.provider_used}/${response.model_used}.`
      );
    } catch (err) {
      setError(err instanceof Error ? err.message : "The incident agent is unavailable.");
      setDossier(null);
      setVerification(null);
    } finally {
      setLoading(false);
    }
  };

  const copy = async () => {
    if (!dossier) return;
    const text = [
      "GUARDIAN AI — INCIDENT RESPONSE DOSSIER",
      `Incident: ${dossier.incident_id}`,
      `Generated: ${formatDateTime(dossier.generated_at)}`,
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
      `Citations:\n${dossier.citations.map((citation) => `- ${citation.title} | ${citation.publisher} | ${citation.source_url}`).join("\n")}`,
      `Disclaimer: ${dossier.disclaimer}`,
    ].join("\n\n");
    try {
      await navigator.clipboard.writeText(text);
      setCopied(true);
      setNotice("Dossier copied to clipboard.");
    } catch {
      setError("Clipboard unavailable. Open the case file to copy or download the draft.");
    }
  };

  return (
    <section className="panel">
      <div className="border-b border-line p-4">
        <div className="flex flex-wrap items-start justify-between gap-3">
          <div className="flex items-start gap-3">
            <span className="grid h-9 w-9 place-items-center rounded-xl bg-brand-soft text-brand-strong">
              <Bot className="h-4 w-4" />
            </span>
            <div>
              <h3 className="text-sm font-semibold text-ink">Incident agent dossier</h3>
              <p className="mt-0.5 max-w-2xl text-xs leading-5 text-muted">
                Assembles timeline, readiness, missing information, safe actions, draft text, citations, and tool trace.
                It does not take external actions.
              </p>
            </div>
          </div>
          <div className="flex flex-wrap gap-1.5">
            {dossier && <Badge>{humanize(dossier.confidence)} confidence</Badge>}
            {dossier && <Badge className={dossier.grounded ? severityTone("success") : severityTone("warning")}>{dossier.grounded ? "Grounded" : "Evidence limited"}</Badge>}
            {dossier?.used_fallback && (
              <Badge className={severityTone("warning")}>
                <WifiOff className="h-3 w-3" />
                Fallback
              </Badge>
            )}
          </div>
        </div>
      </div>

      <div className="p-4">
        <div className="flex flex-col gap-2 sm:flex-row">
          <input
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="Optional follow-up, e.g. what should I do first?"
            className="field min-w-0 flex-1"
          />
          <button type="button" className="btn-primary" onClick={build} disabled={loading}>
            {loading ? <Spinner /> : <Sparkles className="h-4 w-4" />}
            {loading ? "Building dossier…" : dossier ? "Rebuild dossier" : "Build response dossier"}
          </button>
        </div>

        {error && (
          <p className="mt-3 rounded-lg border border-danger/25 bg-danger-soft px-3 py-2 text-sm text-danger-fg">
            {error} No demo dossier is substituted.
          </p>
        )}
        {notice && <p className="mt-3 text-xs text-muted">{notice}</p>}

        {!dossier && !loading && !error && (
          <div className="mt-4">
            <EmptyState
              icon={<Bot className="h-5 w-5" />}
              title="No dossier built yet"
              description="Build on demand after reviewing the incident. The agent reads verified procedures, Guard telemetry, and the existing draft."
            />
          </div>
        )}

        {dossier && (
          <div className="mt-4 space-y-4">
            <div className="rounded-xl border border-brand/20 bg-brand-soft/45 p-4">
              <div className="flex items-center gap-2">
                <ShieldCheck className="h-4 w-4 text-brand-strong" />
                <p className="g-label text-brand-strong">Operational summary</p>
              </div>
              <p className="mt-2 text-sm leading-6 text-ink">{dossier.summary}</p>
              <p className="mt-2 text-xs text-muted">
                Generated {formatDateTime(dossier.generated_at)} · {dossier.provider_used}/{dossier.model_used}
              </p>
              {verification && <TrustVerification verification={verification} className="mt-3" />}
            </div>

            <div className="grid gap-3 lg:grid-cols-3">
              <div className="panel-soft p-3">
                <div className="flex items-center justify-between gap-2">
                  <span className="flex items-center gap-2 text-xs font-semibold text-ink">
                    <Gauge className="h-4 w-4 text-brand" />
                    GD readiness
                  </span>
                  <span className="text-base font-semibold text-ink">{dossier.readiness.score}/100</span>
                </div>
                <div className="mt-2">
                  <Progress value={dossier.readiness.score} tone={dossier.readiness.score < 50 ? "warning" : "brand"} />
                </div>
                <p className="mt-1.5 text-xs capitalize text-muted">{dossier.readiness.level} readiness</p>
                <ul className="mt-2 space-y-1">
                  {dossier.readiness.observed.slice(0, 5).map((signal) => (
                    <li key={signal} className="flex gap-2 text-xs leading-5 text-ink">
                      <CheckCircle2 className="mt-0.5 h-3.5 w-3.5 shrink-0 text-success" />
                      {signal}
                    </li>
                  ))}
                </ul>
              </div>

              <div className="panel-soft p-3">
                <div className="flex items-center gap-2 text-xs font-semibold text-warning-fg">
                  <AlertTriangle className="h-4 w-4" />
                  Missing information
                </div>
                {dossier.missing_info.length === 0 ? (
                  <p className="mt-2 text-xs leading-5 text-muted">
                    Core fields are present. Verify NID, purchase invoice, and location before filing.
                  </p>
                ) : (
                  <ul className="mt-2 space-y-1.5">
                    {dossier.missing_info.slice(0, 7).map((item) => (
                      <li key={item} className="flex gap-2 text-xs leading-5 text-ink">
                        <span className="mt-1.5 h-1 w-1 shrink-0 rounded-full bg-warning" />
                        {item}
                      </li>
                    ))}
                  </ul>
                )}
              </div>

              <div className="panel-soft p-3">
                <div className="flex items-center gap-2 text-xs font-semibold text-ink">
                  <MapPin className="h-4 w-4 text-brand" />
                  Guard context
                </div>
                {dossier.guard_context ? (
                  <div className="mt-2 space-y-1.5 text-xs text-muted">
                    <p className="font-medium text-ink">{dossier.guard_context.label}</p>
                    <p>
                      {dossier.guard_context.armed ? "Armed" : "Not armed"} ·{" "}
                      {dossier.guard_context.lockdown_active ? "Lockdown active" : "No lockdown"}
                    </p>
                    <p>
                      SIM {dossier.guard_context.sim_state || "unknown"} · battery{" "}
                      {dossier.guard_context.battery_percent != null
                        ? `${dossier.guard_context.battery_percent}%`
                        : "unknown"}
                    </p>
                    <p>
                      Location{" "}
                      {dossier.guard_context.location_age_seconds != null
                        ? `${Math.round(dossier.guard_context.location_age_seconds / 60)}m old`
                        : "unknown"}
                    </p>
                    {dossier.guard_context.latest_events.slice(0, 3).map((event, index) => (
                      <p key={`${event.event_type}-${index}`} className="leading-5">
                        <span className="font-medium text-ink">{humanize(event.severity)}</span> · {event.note}
                      </p>
                    ))}
                  </div>
                ) : (
                  <p className="mt-2 text-xs leading-5 text-muted">No Guard telemetry attached to this incident.</p>
                )}
              </div>
            </div>

            <div className="grid gap-3 lg:grid-cols-2">
              <div className="panel-soft p-3">
                <div className="flex items-center gap-2 text-xs font-semibold text-ink">
                  <ListChecks className="h-4 w-4 text-brand" />
                  Next safe actions
                </div>
                <div className="mt-2 space-y-2">
                  {dossier.next_actions.map((action) => (
                    <div key={action.key} className="rounded-lg border border-line bg-surface p-2.5">
                      <div className="flex flex-wrap items-center justify-between gap-2">
                        <p className="text-xs font-semibold text-ink">
                          {action.completed ? "✓ " : ""}
                          {action.title}
                        </p>
                        <Badge className={severityTone(action.priority)}>{humanize(action.priority)}</Badge>
                      </div>
                      <p className="mt-1 text-xs leading-5 text-muted">{action.detail}</p>
                      <p className="mt-1 text-xs text-muted">{action.timeframe}</p>
                    </div>
                  ))}
                </div>
              </div>

              <div className="panel-soft p-3">
                <div className="flex items-center justify-between gap-2">
                  <div className="flex items-center gap-2 text-xs font-semibold text-ink">
                    <FileText className="h-4 w-4 text-brand" />
                    Draft text
                  </div>
                  <button type="button" className="btn-ghost h-7 px-2 text-xs" onClick={copy}>
                    {copied ? <CheckCircle2 className="h-3.5 w-3.5" /> : <ClipboardCopy className="h-3.5 w-3.5" />}
                    {copied ? "Copied" : "Copy dossier"}
                  </button>
                </div>
                <pre className="mt-2 max-h-72 overflow-auto whitespace-pre-wrap rounded-lg border border-line bg-surface p-3 text-xs leading-5 text-ink thin-scrollbar">
                  {dossier.draft || "No draft text returned."}
                </pre>
                <button type="button" className="btn-soft mt-2 w-full" onClick={() => onOpenCaseFile(dossier.incident_id)}>
                  <FileText className="h-4 w-4" />
                  Open full case file
                </button>
              </div>
            </div>

            {dossier.citations.length > 0 && (
              <div className="panel-soft p-3">
                <p className="g-label mb-2">Verified sources</p>
                <div className="flex flex-wrap gap-2">
                  {dossier.citations.map((citation) => (
                    <a
                      key={citation.doc_id}
                      href={citation.source_url}
                      target="_blank"
                      rel="noreferrer"
                      className="inline-flex items-center gap-1.5 rounded-lg border border-line bg-surface px-2.5 py-1.5 text-xs text-brand-strong hover:border-brand/30"
                    >
                      <ExternalLink className="h-3.5 w-3.5" />
                      {citation.publisher || citation.title}
                    </a>
                  ))}
                </div>
              </div>
            )}

            <div className="grid gap-3 text-xs text-muted lg:grid-cols-2">
              <div>
                <p className="g-label mb-1.5">Tool trace</p>
                <div className="space-y-1">
                  {dossier.tool_trace.map((item, index) => (
                    <p key={`${item.tool}-${index}`} className="flex flex-wrap gap-1.5">
                      <span className="font-medium text-ink">{item.tool}</span>
                      <span className={classNames(item.status === "ok" ? "text-success-fg" : "text-warning-fg")}>{item.status}</span>
                      {item.detail && <span>· {item.detail}</span>}
                    </p>
                  ))}
                </div>
              </div>
              <div>
                <p className="g-label mb-1.5">Generated</p>
                <p>{formatDateTime(dossier.generated_at)} · {relativeTime(dossier.generated_at)}</p>
                <p className="mt-2 leading-5">{dossier.disclaimer}</p>
              </div>
            </div>
          </div>
        )}
      </div>
    </section>
  );
}
