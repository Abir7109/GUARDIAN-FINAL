"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import {
  ArrowLeft,
  ClipboardCopy,
  Download,
  ExternalLink,
  FileText,
  Search,
  Sparkles,
  TriangleAlert,
} from "lucide-react";
import { apiFetch } from "@/lib/api";
import type { CaseFileDetail, CaseFileListItem } from "@/lib/api";
import { downloadCaseFilePdf } from "@/lib/pdf";
import {
  caseFileTone,
  classNames,
  formatDateTime,
  humanize,
  relativeTime,
  severityTone,
} from "@/lib/admin-ui";
import { Badge, EmptyState, PageHeader, Spinner } from "@/components/admin/ui";

type Payload = {
  occurred_at?: string;
  location?: string;
  location_accuracy_meters?: number | null;
  coordinates_available?: boolean;
  device_description?: string;
  imei_masked?: string;
  narrative?: string;
  actions_completed?: string[];
  timeline_count?: number;
};

export default function CaseFilesWorkspace({
  token,
  caseFiles,
  requestedIncidentId,
  isAdmin,
  onRefresh,
  onOpenIncident,
  onToast,
}: {
  token: string;
  caseFiles: CaseFileListItem[];
  requestedIncidentId: string | null;
  isAdmin: boolean;
  onRefresh: () => Promise<void>;
  onOpenIncident: (incidentId: string) => void;
  onToast: (tone: "success" | "danger" | "warning" | "info", title: string, message?: string) => void;
}) {
  const [query, setQuery] = useState("");
  const [filter, setFilter] = useState("all");
  const [selected, setSelected] = useState<CaseFileDetail | null>(null);
  const [selectedListId, setSelectedListId] = useState<string | null>(null);
  const [loading, setLoading] = useState(false);
  const [regenerating, setRegenerating] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const openSeqRef = useRef(0);
  const regenSeqRef = useRef(0);
  const selectedIncidentRef = useRef<string | null>(null);

  const open = async (incidentId: string) => {
    const seq = ++openSeqRef.current;
    regenSeqRef.current += 1;
    selectedIncidentRef.current = incidentId;
    setLoading(true);
    setRegenerating(false);
    setError("");
    setNotice("");
    setSelectedListId(incidentId);
    try {
      const detail = await apiFetch<CaseFileDetail>(`/admin/incidents/${incidentId}/case-file`, {}, token);
      if (seq === openSeqRef.current) setSelected(detail);
    } catch (err) {
      if (seq === openSeqRef.current) {
        setSelected(null);
        setError(err instanceof Error ? err.message : "Failed to load case file");
      }
    } finally {
      if (seq === openSeqRef.current) setLoading(false);
    }
  };

  const closeDetail = () => {
    openSeqRef.current += 1;
    regenSeqRef.current += 1;
    selectedIncidentRef.current = null;
    setSelected(null);
    setSelectedListId(null);
    setLoading(false);
    setRegenerating(false);
  };

  useEffect(() => {
    if (!requestedIncidentId) return;
    void open(requestedIncidentId);
  }, [requestedIncidentId]);

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase();
    return [...caseFiles]
      .filter((file) => filter === "all" || file.incident_status === filter)
      .filter((file) =>
        needle
          ? [file.incident_title, file.category, file.device_name, file.owner_email, file.draft_preview]
              .filter(Boolean)
              .join(" ")
              .toLowerCase()
              .includes(needle)
          : true
      )
      .sort((a, b) => new Date(b.created_at).getTime() - new Date(a.created_at).getTime());
  }, [caseFiles, filter, query]);

  const copy = async () => {
    if (!selected?.draft_text) {
      setError("No draft text is available to copy.");
      return;
    }
    try {
      await navigator.clipboard.writeText(selected.draft_text);
      setNotice("GD draft copied. Paste it into the Online GD form or print it for the Thana.");
    } catch {
      setError("Clipboard unavailable. Use Download PDF instead.");
    }
  };

  const regenerate = async () => {
    if (!selected || regenerating) return;
    const incidentId = selected.incident_id;
    const beforeVersion = selected.draft_version ?? 0;
    const seq = ++regenSeqRef.current;
    const isCurrent = () => seq === regenSeqRef.current && selectedIncidentRef.current === incidentId;
    setRegenerating(true);
    setError("");
    setNotice("AI enhancement queued. Polling for the new draft…");
    try {
      await apiFetch(`/admin/case-files/${incidentId}/regenerate`, { method: "POST" }, token);
      for (let attempt = 0; attempt < 6; attempt += 1) {
        await new Promise((resolve) => window.setTimeout(resolve, 2000));
        if (!isCurrent()) return;
        const detail = await apiFetch<CaseFileDetail>(`/admin/incidents/${incidentId}/case-file`, {}, token);
        if (!isCurrent()) return;
        if ((detail.draft_version ?? 0) > beforeVersion) {
          setSelected(detail);
          setNotice(
            detail.draft_source === "backend_ai"
              ? "AI-enhanced case file is ready."
              : "Case file refreshed with the deterministic fallback."
          );
          await onRefresh();
          return;
        }
      }
      if (!isCurrent()) return;
      setNotice("AI enhancement is still processing. Refresh the case file to check again.");
      await onRefresh();
    } catch (err) {
      if (isCurrent()) setError(err instanceof Error ? err.message : "Failed to queue regeneration");
    } finally {
      if (seq === regenSeqRef.current) setRegenerating(false);
    }
  };

  const payload = (selected?.structured_payload || {}) as Payload;

  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Investigate"
        title="Case files"
        description="Structured GD drafts, missing information, evidence timelines, and downloadable filing packs."
        actions={<Badge>{caseFiles.length} available</Badge>}
      />

      <div className="grid gap-4 xl:grid-cols-[minmax(20rem,0.8fr)_minmax(0,1.4fr)]">
        <section className="panel overflow-hidden">
          <div className="space-y-2 border-b border-line p-3">
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted" />
              <input className="field pl-9" placeholder="Search case files…" value={query} onChange={(event) => setQuery(event.target.value)} />
            </div>
            <select className="field h-9" value={filter} onChange={(event) => setFilter(event.target.value)}>
              <option value="all">All incident statuses</option>
              <option value="active">Active incidents</option>
              <option value="submitted_for_review">Submitted for review</option>
              <option value="under_review">Under review</option>
              <option value="additional_info_requested">Additional info requested</option>
              <option value="approved">Approved</option>
              <option value="closed">Closed</option>
            </select>
          </div>
          <div className="max-h-[calc(100vh-16rem)] divide-y divide-line overflow-y-auto thin-scrollbar">
            {filtered.length === 0 ? (
              <EmptyState icon={<FileText className="h-5 w-5" />} title="No case files" description="Case files are generated from incident reports." />
            ) : (
              filtered.map((file) => (
                <button
                  key={file.id}
                  type="button"
                  onClick={() => open(file.incident_id)}
                  className={classNames(
                    "w-full px-4 py-3 text-left transition",
                    selectedListId === file.incident_id ? "bg-brand-soft/60" : "hover:bg-subtle"
                  )}
                >
                  <div className="flex flex-wrap items-center gap-1.5">
                    <span className="truncate text-sm font-medium text-ink">{file.incident_title}</span>
                    <Badge className={caseFileTone(file.case_file_status)}>{humanize(file.case_file_status)}</Badge>
                  </div>
                  <p className="mt-0.5 truncate text-xs text-muted">
                    {humanize(file.category)} · {file.device_name || "Unknown device"} · v{file.version}
                  </p>
                  <p className="mt-1 line-clamp-2 text-xs leading-5 text-muted">{file.draft_preview}</p>
                  <p className="mt-1 text-xs text-muted">
                    {file.owner_email || file.owner_name || "Owner unknown"} · {relativeTime(file.created_at)}
                  </p>
                </button>
              ))
            )}
          </div>
        </section>

        <div className="min-w-0">
          {!selected ? (
            <section className="panel">
              <EmptyState
                icon={<FileText className="h-5 w-5" />}
                title={loading ? "Loading case file…" : "Select a case file"}
                description="Structured facts, missing information, timeline, and the official internal draft."
              />
            </section>
          ) : (
            <section className="space-y-4">
              <div className="panel overflow-hidden">
                <div className="border-b border-line p-4">
                  <button
                    type="button"
                    onClick={closeDetail}
                    className="mb-2 inline-flex items-center gap-1 text-xs text-muted hover:text-ink xl:hidden"
                  >
                    <ArrowLeft className="h-3.5 w-3.5" />
                    Back to list
                  </button>
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div className="min-w-0">
                      <div className="flex flex-wrap items-center gap-2">
                        <h2 className="text-lg font-semibold tracking-tight text-ink">{selected.title}</h2>
                        <Badge className={caseFileTone(selected.case_file_status)}>{humanize(selected.case_file_status)}</Badge>
                        {selected.is_official_gd && <Badge className={severityTone("warning")}>Official GD copy</Badge>}
                      </div>
                      <p className="mt-1 text-sm text-muted">
                        {humanize(selected.category)} · {selected.device_name || "Unknown device"} · v{selected.draft_version ?? 1} ·{" "}
                        {selected.draft_source || "draft source unknown"}
                      </p>
                    </div>
                    <div className="flex flex-wrap gap-1.5">
                      <button type="button" className="btn-soft" onClick={copy}>
                        <ClipboardCopy className="h-4 w-4" />
                        Copy draft
                      </button>
                      <button type="button" className="btn-primary" onClick={() => downloadCaseFilePdf(selected)}>
                        <Download className="h-4 w-4" />
                        PDF
                      </button>
                      {isAdmin && (
                        <button type="button" className="btn-ghost" onClick={regenerate} disabled={regenerating}>
                          {regenerating ? <Spinner /> : <Sparkles className="h-4 w-4" />}
                          Regenerate
                        </button>
                      )}
                      <button type="button" className="btn-ghost" onClick={() => onOpenIncident(selected.incident_id)}>
                        <ExternalLink className="h-4 w-4" />
                        Incident
                      </button>
                    </div>
                  </div>
                  {notice && <p className="mt-2 text-xs text-muted">{notice}</p>}
                  {error && <p className="mt-2 rounded-lg border border-danger/25 bg-danger-soft px-3 py-2 text-xs text-danger-fg">{error}</p>}
                </div>

                <div className="grid gap-px bg-line sm:grid-cols-3">
                  {[
                    ["Occurred", payload.occurred_at ? formatDateTime(payload.occurred_at) : "Not provided"],
                    ["Location", payload.location || "Not provided"],
                    ["Coordinates", payload.coordinates_available ? "Available in packet" : "Not captured"],
                    ["Device", payload.device_description || "Not provided"],
                    ["IMEI", payload.imei_masked || "Not provided"],
                    ["Timeline", `${selected.timeline.length} entries`],
                  ].map(([label, value]) => (
                    <div key={label} className="bg-surface px-4 py-2.5">
                      <p className="g-label">{label}</p>
                      <p className="mt-0.5 truncate text-xs text-ink">{value}</p>
                    </div>
                  ))}
                </div>

                <div className="space-y-4 p-4">
                  {selected.missing_information.length > 0 && (
                    <div className="rounded-xl border border-warning/25 bg-warning-soft/60 p-3">
                      <p className="flex items-center gap-2 text-xs font-semibold text-warning-fg">
                        <TriangleAlert className="h-3.5 w-3.5" />
                        Missing information
                      </p>
                      <p className="mt-1 text-xs leading-5 text-warning-fg">{selected.missing_information.join(" • ")}</p>
                    </div>
                  )}

                  <div>
                    <p className="g-label mb-1.5">Evidence timeline</p>
                    <div className="space-y-0">
                      {selected.timeline.length === 0 && <p className="text-xs text-muted">No timeline entries.</p>}
                      {selected.timeline.map((entry, index) => (
                        <div key={`${entry.timestamp}-${index}`} className="flex gap-3">
                          <div className="flex flex-col items-center">
                            <span className="mt-1.5 h-2 w-2 rounded-full bg-brand" />
                            {index < selected.timeline.length - 1 && <span className="my-0.5 w-px flex-1 bg-line" />}
                          </div>
                          <div className="pb-3">
                            <p className="text-xs font-medium text-ink">
                              {humanize(entry.event_type)} · {entry.actor_role}
                            </p>
                            <p className="text-xs text-muted">{entry.note}</p>
                            <p className="text-xs text-muted">{formatDateTime(entry.timestamp)}</p>
                          </div>
                        </div>
                      ))}
                    </div>
                  </div>

                  <div>
                    <div className="mb-1.5 flex flex-wrap items-center justify-between gap-2">
                      <p className="g-label">Draft text</p>
                      <button type="button" className="btn-ghost h-7 px-2 text-xs" onClick={copy}>
                        <ClipboardCopy className="h-3.5 w-3.5" />
                        Copy
                      </button>
                    </div>
                    <pre className="max-h-[32rem] overflow-auto whitespace-pre-wrap rounded-xl border border-line bg-subtle p-4 text-xs leading-6 text-ink thin-scrollbar">
                      {selected.draft_text || "No draft text returned. Regenerate to create one."}
                    </pre>
                  </div>

                  <p className="rounded-lg border border-line bg-surface px-3 py-2 text-xs leading-5 text-muted">
                    {selected.disclaimer}
                  </p>
                </div>
              </div>

              <div className="panel p-4">
                <p className="text-sm font-semibold text-ink">Filing checklist</p>
                <div className="mt-2 grid gap-2 text-xs sm:grid-cols-2">
                  {[
                    ["Copy the verified draft", "Paste into the official Online GD form or print for the Thana."],
                    ["Attach evidence", "IMEI invoice, NID, screenshots, and any incident photos."],
                    ["Collect the GD number and date", "Record the official number after the officer files it."],
                    ["Keep the internal draft separate", "The case file is not itself a filed GD."],
                  ].map(([title, detail]) => (
                    <div key={title} className="rounded-lg border border-line bg-subtle px-3 py-2">
                      <p className="font-medium text-ink">{title}</p>
                      <p className="mt-0.5 leading-5 text-muted">{detail}</p>
                    </div>
                  ))}
                </div>
              </div>
            </section>
          )}
        </div>
      </div>
    </div>
  );
}
