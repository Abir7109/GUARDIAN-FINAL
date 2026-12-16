"use client";

import React, { useEffect, useMemo, useState } from "react";
import {
  AlertTriangle,
  ArrowLeft,
  CheckCircle2,
  ChevronRight,
  FileText,
  FileWarning,
  Search,
  ShieldAlert,
  Sparkles,
} from "lucide-react";
import type { AdminIncident, AIAssessment } from "@/lib/api";
import { apiFetch } from "@/lib/api";
import {
  classNames,
  formatDateTime,
  humanize,
  incidentTone,
  relativeTime,
  severityTone,
} from "@/lib/admin-ui";
import { Badge, EmptyState, PageHeader, Spinner } from "@/components/admin/ui";
import IncidentDossier from "@/components/admin/IncidentDossier";

const REVIEW_TRANSITIONS: Record<string, string[]> = {
  submitted_for_review: ["under_review", "additional_info_requested", "closed"],
  under_review: ["additional_info_requested", "approved", "closed"],
  additional_info_requested: ["under_review", "closed"],
  approved: ["closed"],
  closed: [],
};

const REVIEW_LABELS: Record<string, string> = {
  submitted_for_review: "Submit for review",
  under_review: "Mark under review",
  additional_info_requested: "Request additional info",
  approved: "Approve internal draft",
  closed: "Close internal review",
};

const REVIEW_STATUSES = new Set(["submitted_for_review", "under_review", "additional_info_requested"]);

function defaultDecision(status: string): string {
  if (status === "under_review") return "approved";
  return REVIEW_TRANSITIONS[status]?.[0] ?? "";
}

type Toast = (tone: "success" | "danger" | "warning" | "info", title: string, message?: string) => void;

export default function IncidentsWorkspace({
  token,
  incidents,
  selectedId,
  onSelect,
  onOpenCaseFile,
  onRefresh,
  onToast,
}: {
  token: string;
  incidents: AdminIncident[];
  selectedId: string | null;
  onSelect: (incidentId: string | null) => void;
  onOpenCaseFile: (incidentId: string) => void;
  onRefresh: () => Promise<void>;
  onToast: Toast;
}) {
  const [query, setQuery] = useState("");
  const [filter, setFilter] = useState<"all" | "active" | "review" | "closed">("all");
  const [reviewDecision, setReviewDecision] = useState("");
  const [reviewNotes, setReviewNotes] = useState("");
  const [reviewBusy, setReviewBusy] = useState(false);
  const [reviewError, setReviewError] = useState("");
  const [assessment, setAssessment] = useState<AIAssessment | null>(null);
  const [assessmentBusy, setAssessmentBusy] = useState(false);
  const [assessmentError, setAssessmentError] = useState("");
  const [summaryBusy, setSummaryBusy] = useState(false);

  const selected = incidents.find((incident) => incident.id === selectedId) ?? null;

  useEffect(() => {
    if (!selected) return;
    setReviewDecision(defaultDecision(selected.status));
    setReviewNotes("");
    setReviewError("");
    setAssessment(null);
    setAssessmentError("");
  }, [selected?.id]);

  useEffect(() => {
    if (!selected) return;
    const transitions = REVIEW_TRANSITIONS[selected.status] ?? [];
    setReviewDecision((current) => (transitions.includes(current) ? current : defaultDecision(selected.status)));
  }, [selected?.status]);

  const counts = useMemo(
    () => ({
      all: incidents.length,
      active: incidents.filter((incident) => incident.status === "active").length,
      review: incidents.filter((incident) => REVIEW_STATUSES.has(incident.status)).length,
      closed: incidents.filter((incident) => incident.status === "closed" || incident.status === "rejected").length,
    }),
    [incidents]
  );

  const queue = useMemo(() => {
    const needle = query.trim().toLowerCase();
    return incidents
      .filter((incident) => {
        if (filter === "active" && incident.status !== "active") return false;
        if (filter === "review" && !REVIEW_STATUSES.has(incident.status)) return false;
        if (filter === "closed" && incident.status !== "closed" && incident.status !== "rejected") return false;
        if (!needle) return true;
        return [incident.title, incident.category, incident.device_name, incident.imei_masked, incident.status]
          .filter(Boolean)
          .join(" ")
          .toLowerCase()
          .includes(needle);
      })
      .sort((a, b) => {
        const rank = (status: string) =>
          status === "active" ? 0 : status === "additional_info_requested" ? 1 : REVIEW_STATUSES.has(status) ? 2 : 4;
        return rank(a.status) - rank(b.status) || new Date(b.occurred_at).getTime() - new Date(a.occurred_at).getTime();
      });
  }, [incidents, filter, query]);

  const availableDecisions = selected ? REVIEW_TRANSITIONS[selected.status] ?? [] : [];

  const submitReview = async () => {
    if (!selected || reviewNotes.trim().length < 3 || reviewBusy) return;
    if (!availableDecisions.includes(reviewDecision)) {
      setReviewError("That review decision is not valid for the current status.");
      return;
    }
    setReviewBusy(true);
    setReviewError("");
    try {
      await apiFetch(
        `/admin/incidents/${selected.id}/review`,
        {
          method: "POST",
          body: JSON.stringify({ decision: reviewDecision, notes: reviewNotes.trim() }),
        },
        token
      );
      setReviewNotes("");
      onToast("success", "Review recorded", `${humanize(reviewDecision)} for ${selected.title}.`);
      await onRefresh();
    } catch (err) {
      setReviewError(err instanceof Error ? err.message : "Review submission failed");
    } finally {
      setReviewBusy(false);
    }
  };

  const runAssessment = async () => {
    if (!selected || assessmentBusy) return;
    setAssessmentBusy(true);
    setAssessmentError("");
    try {
      setAssessment(await apiFetch<AIAssessment>(`/ai/assess/${selected.id}`, {}, token));
    } catch (err) {
      setAssessmentError(err instanceof Error ? err.message : "AI assessment failed");
    } finally {
      setAssessmentBusy(false);
    }
  };

  const generateSummary = async () => {
    if (!selected || summaryBusy) return;
    setSummaryBusy(true);
    try {
      const response = await apiFetch<{ summary: string; provider_used: string; used_fallback: boolean }>(
        `/ai/summarise?incident_id=${encodeURIComponent(selected.id)}`,
        { method: "POST" },
        token
      );
      onToast(
        response.used_fallback ? "warning" : "success",
        "AI summary generated",
        response.used_fallback
          ? "Generated with the deterministic fallback."
          : `Generated with ${response.provider_used}.`
      );
      await onRefresh();
    } catch (err) {
      onToast("danger", "AI summary failed", err instanceof Error ? err.message : undefined);
    } finally {
      setSummaryBusy(false);
    }
  };

  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Investigate"
        title="Incidents"
        description="Triage active reports and clear the review queue. AI outputs are evidence-limited and require operator review."
        actions={
          <Badge className={severityTone(counts.active > 0 ? "critical" : "success")}>
            {counts.active} active
          </Badge>
        }
      />

      <div className="grid gap-4 xl:grid-cols-[minmax(20rem,0.82fr)_minmax(0,1.35fr)]">
        <section className="panel overflow-hidden">
          <div className="space-y-3 border-b border-line p-3">
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted" />
              <input
                className="field pl-9"
                placeholder="Search title, device, IMEI, status…"
                value={query}
                onChange={(event) => setQuery(event.target.value)}
              />
            </div>
            <div className="flex flex-wrap gap-1">
              {(["all", "active", "review", "closed"] as const).map((item) => (
                <button
                  key={item}
                  type="button"
                  onClick={() => setFilter(item)}
                  className={
                    filter === item
                      ? "rounded-lg bg-brand-soft px-2.5 py-1.5 text-xs font-semibold capitalize text-brand-strong"
                      : "rounded-lg px-2.5 py-1.5 text-xs capitalize text-muted hover:bg-subtle hover:text-ink"
                  }
                >
                  {item} <span className="tabular opacity-70">{counts[item]}</span>
                </button>
              ))}
            </div>
          </div>
          <div className="max-h-[calc(100vh-15rem)] divide-y divide-line overflow-y-auto thin-scrollbar">
            {queue.length === 0 ? (
              <EmptyState icon={<FileWarning className="h-5 w-5" />} title="No incidents match" description="Change the filter or search terms." />
            ) : (
              queue.map((incident) => (
                <button
                  key={incident.id}
                  type="button"
                  onClick={() => onSelect(incident.id)}
                  className={classNames(
                    "flex w-full items-start gap-3 px-4 py-3 text-left transition",
                    selectedId === incident.id ? "bg-brand-soft/60" : "hover:bg-subtle"
                  )}
                >
                  <span
                    className={classNames(
                      "mt-0.5 grid h-8 w-8 shrink-0 place-items-center rounded-lg",
                      incident.status === "active" ? "bg-danger-soft text-danger-fg" : "bg-subtle text-muted"
                    )}
                  >
                    {incident.status === "active" ? <ShieldAlert className="h-4 w-4" /> : <FileWarning className="h-4 w-4" />}
                  </span>
                  <span className="min-w-0 flex-1">
                    <span className="flex flex-wrap items-center gap-1.5">
                      <span className="truncate text-sm font-medium text-ink">{incident.title}</span>
                      <Badge className={incidentTone(incident.status)}>{humanize(incident.status)}</Badge>
                    </span>
                    <span className="mt-0.5 block truncate text-xs text-muted">
                      {humanize(incident.category)} · {incident.device_name || "Unknown device"} · {relativeTime(incident.occurred_at)}
                    </span>
                  </span>
                  <ChevronRight className="mt-1 h-4 w-4 shrink-0 text-muted" />
                </button>
              ))
            )}
          </div>
        </section>

        <div className="min-w-0">
          {!selected ? (
            <section className="panel">
              <EmptyState
                icon={<FileWarning className="h-5 w-5" />}
                title="Select an incident"
                description="Open a report to review evidence, run readiness checks, and record a review decision."
              />
            </section>
          ) : (
            <section className="space-y-4">
              <div className="panel overflow-hidden">
                <div className="border-b border-line p-4">
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="min-w-0">
                      <button
                        type="button"
                        onClick={() => onSelect(null)}
                        className="mb-2 inline-flex items-center gap-1 text-xs text-muted hover:text-ink xl:hidden"
                      >
                        <ArrowLeft className="h-3.5 w-3.5" />
                        Back to queue
                      </button>
                      <div className="flex flex-wrap items-center gap-2">
                        <h2 className="text-lg font-semibold tracking-tight text-ink">{selected.title}</h2>
                        <Badge className={incidentTone(selected.status)}>{humanize(selected.status)}</Badge>
                      </div>
                      <p className="mt-1 text-sm text-muted">
                        {humanize(selected.category)} · {selected.device_name || "Unknown device"} · {relativeTime(selected.occurred_at)}
                      </p>
                    </div>
                    <div className="flex flex-wrap gap-2">
                      <button type="button" className="btn-soft" onClick={() => onOpenCaseFile(selected.id)}>
                        <FileText className="h-4 w-4" />
                        Case file
                      </button>
                      <button type="button" className="btn-ghost" onClick={generateSummary} disabled={summaryBusy}>
                        {summaryBusy ? <Spinner /> : <Sparkles className="h-4 w-4" />}
                        AI summary
                      </button>
                    </div>
                  </div>
                </div>

                <div className="grid gap-px bg-line sm:grid-cols-3">
                  {[
                    { label: "Occurred", value: formatDateTime(selected.occurred_at) },
                    { label: "Updated", value: formatDateTime(selected.updated_at) },
                    { label: "IMEI", value: selected.imei_masked || "Not captured" },
                  ].map((field) => (
                    <div key={field.label} className="bg-surface px-4 py-3">
                      <p className="g-label">{field.label}</p>
                      <p className="mt-1 text-xs text-ink">{field.value}</p>
                    </div>
                  ))}
                </div>

                <div className="space-y-4 p-4">
                  {selected.ai_summary && (
                    <div className="rounded-xl border border-brand/20 bg-brand-soft/50 p-3">
                      <p className="flex items-center gap-2 text-xs font-semibold text-brand-strong">
                        <Sparkles className="h-3.5 w-3.5" />
                        AI summary
                      </p>
                      <p className="mt-1.5 text-sm leading-6 text-ink">{selected.ai_summary}</p>
                    </div>
                  )}

                  {selected.missing_fields.length > 0 && (
                    <div className="rounded-xl border border-warning/25 bg-warning-soft/60 p-3">
                      <p className="flex items-center gap-2 text-xs font-semibold text-warning-fg">
                        <AlertTriangle className="h-3.5 w-3.5" />
                        Missing information
                      </p>
                      <p className="mt-1 text-xs leading-5 text-warning-fg">{selected.missing_fields.join(" • ")}</p>
                    </div>
                  )}

                  {selected.reviewer_notes && (
                    <div>
                      <p className="g-label mb-1">Previous reviewer notes</p>
                      <p className="rounded-lg border border-line bg-subtle p-3 text-sm leading-6 text-ink">
                        {selected.reviewer_notes}
                      </p>
                    </div>
                  )}

                  <div className="grid gap-3 md:grid-cols-2">
                    <div className="panel-soft p-3">
                      <div className="flex items-center justify-between gap-2">
                        <div>
                          <p className="text-sm font-semibold text-ink">GD readiness assessment</p>
                          <p className="mt-0.5 text-xs text-muted">Rule-based checks from the live incident payload.</p>
                        </div>
                        <button type="button" className="btn-ghost h-8 px-2" onClick={runAssessment} disabled={assessmentBusy}>
                          {assessmentBusy ? <Spinner /> : <Sparkles className="h-4 w-4" />}
                          Run
                        </button>
                      </div>
                      {assessmentError && <p className="mt-2 text-xs text-danger-fg">{assessmentError}</p>}
                      {assessment && (
                        <div className="mt-3 space-y-2">
                          <div className="flex items-center justify-between">
                            <span className="text-xs text-muted">Readiness</span>
                            <span className="text-sm font-semibold text-ink">{assessment.gd_readiness_score}/100</span>
                          </div>
                          <p className="text-xs leading-5 text-ink">{assessment.recommended_next_action}</p>
                          {assessment.missing_information.length > 0 && (
                            <p className="text-xs leading-5 text-warning-fg">
                              Missing: {assessment.missing_information.join(", ")}
                            </p>
                          )}
                        </div>
                      )}
                      {!assessment && !assessmentError && !assessmentBusy && (
                        <p className="mt-2 text-xs text-muted">Run an assessment to see missing fields and the next safe action.</p>
                      )}
                    </div>

                    <div className="panel-soft p-3">
                      <p className="text-sm font-semibold text-ink">Review decision</p>
                      {availableDecisions.length === 0 ? (
                        <p className="mt-1 text-xs leading-5 text-muted">
                          This status has no further automatic transitions. Use the case file for any follow-up.
                        </p>
                      ) : (
                        <>
                          <div className="mt-2 flex flex-wrap gap-1.5">
                            {availableDecisions.map((decision) => (
                              <button
                                key={decision}
                                type="button"
                                onClick={() => setReviewDecision(decision)}
                                className={classNames(
                                  "rounded-lg border px-2.5 py-1.5 text-xs font-medium transition",
                                  reviewDecision === decision
                                    ? "border-brand/35 bg-brand-soft text-brand-strong"
                                    : "border-line bg-surface text-muted hover:border-brand/25 hover:text-ink"
                                )}
                              >
                                {REVIEW_LABELS[decision] || humanize(decision)}
                              </button>
                            ))}
                          </div>
                          <textarea
                            className="field mt-2"
                            rows={3}
                            placeholder="Review notes (required, stored in audit log)"
                            value={reviewNotes}
                            onChange={(event) => setReviewNotes(event.target.value)}
                          />
                          {reviewError && <p className="mt-1.5 text-xs text-danger-fg">{reviewError}</p>}
                          <button
                            type="button"
                            className="btn-primary mt-2 w-full"
                            onClick={submitReview}
                            disabled={reviewBusy || reviewNotes.trim().length < 3 || !reviewDecision}
                          >
                            {reviewBusy ? <Spinner /> : <CheckCircle2 className="h-4 w-4" />}
                            {reviewBusy ? "Recording review…" : REVIEW_LABELS[reviewDecision] || "Record review"}
                          </button>
                        </>
                      )}
                    </div>
                  </div>
                </div>
              </div>

              <IncidentDossier incidentId={selected.id} token={token} onOpenCaseFile={onOpenCaseFile} />
            </section>
          )}
        </div>
      </div>
    </div>
  );
}
