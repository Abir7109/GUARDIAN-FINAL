"use client";

import React, { useMemo, useRef, useState } from "react";
import {
  ArrowLeft,
  CheckCircle2,
  Download,
  FileText,
  Link2,
  MessageSquare,
  Phone,
  RefreshCw,
  Search,
  ShieldAlert,
  User,
} from "lucide-react";
import { apiFetch } from "@/lib/api";
import type { GdIntakeResponse, GdIntakeSubmissionRow } from "@/lib/api";
import { classNames, formatDateTime, humanize, relativeTime, severityTone } from "@/lib/admin-ui";
import { Badge, ConfirmDialog, EmptyState, PageHeader, Spinner } from "@/components/admin/ui";

type Toast = (tone: "success" | "danger" | "warning" | "info", title: string, message?: string) => void;

function statusTone(status: string) {
  if (["ready", "sent", "finalized", "opened", "delivered", "submitted"].includes(status)) return severityTone("success");
  if (["failed", "revoked", "expired", "error"].includes(status)) return severityTone("critical");
  return severityTone("warning");
}

export default function GdIntakeWorkspace({
  token,
  data,
  isAdmin,
  loading,
  error,
  onRefresh,
  onToast,
}: {
  token: string;
  data: GdIntakeResponse;
  isAdmin: boolean;
  loading: boolean;
  error: string;
  onRefresh: () => Promise<void>;
  onToast: Toast;
}) {
  const [query, setQuery] = useState("");
  const [filter, setFilter] = useState("all");
  const [selected, setSelected] = useState<GdIntakeSubmissionRow | null>(null);
  const [detailLoading, setDetailLoading] = useState(false);
  const [actionBusy, setActionBusy] = useState("");
  const [actionError, setActionError] = useState("");
  const [revokeTarget, setRevokeTarget] = useState<{ linkId: string; submissionId: string } | null>(null);
  const loadSeqRef = useRef(0);
  const selectedIdRef = useRef<string | null>(null);

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase();
    return data.submissions
      .filter((submission) => filter === "all" || submission.status === filter)
      .filter((submission) =>
        needle
          ? [submission.reporter_name, submission.reporter_phone_masked, submission.incident_id, submission.status, submission.district, submission.thana]
              .filter(Boolean)
              .join(" ")
              .toLowerCase()
              .includes(needle)
          : true
      )
      .sort((a, b) => new Date(b.submitted_at || 0).getTime() - new Date(a.submitted_at || 0).getTime());
  }, [data.submissions, filter, query]);

  const load = async (submissionId: string) => {
    const seq = ++loadSeqRef.current;
    selectedIdRef.current = submissionId;
    setDetailLoading(true);
    setActionError("");
    try {
      const detail = await apiFetch<GdIntakeSubmissionRow>(
        `/admin/gd-intake/submissions/${encodeURIComponent(submissionId)}`,
        {},
        token
      );
      if (seq === loadSeqRef.current) setSelected(detail);
    } catch (err) {
      if (seq === loadSeqRef.current) {
        setActionError(err instanceof Error ? err.message : "Failed to load submission");
      }
    } finally {
      if (seq === loadSeqRef.current) setDetailLoading(false);
    }
  };

  const closeDetail = () => {
    loadSeqRef.current += 1;
    selectedIdRef.current = null;
    setSelected(null);
    setDetailLoading(false);
    setActionError("");
  };

  const runAction = async (label: string, path: string, success: string) => {
    if (!selected || actionBusy) return;
    const submissionId = selected.id;
    setActionBusy(label);
    setActionError("");
    try {
      const updated = await apiFetch<GdIntakeSubmissionRow>(path, { method: "POST" }, token);
      if (selectedIdRef.current === submissionId) setSelected(updated);
      await onRefresh();
      onToast("success", success);
    } catch (err) {
      const message = err instanceof Error ? err.message : `Failed to ${label.toLowerCase()}`;
      if (selectedIdRef.current === submissionId) setActionError(message);
      onToast("danger", "Action failed", message);
    } finally {
      setActionBusy("");
    }
  };

  const linkAction = async (linkId: string, action: "resend" | "revoke", submissionId: string) => {
    if (!isAdmin || actionBusy) return;
    setActionBusy(`${action}:${linkId}`);
    setActionError("");
    try {
      await apiFetch(`/admin/gd-intake/links/${encodeURIComponent(linkId)}/${action}`, { method: "POST" }, token);
      await onRefresh();
      if (selectedIdRef.current === submissionId) await load(submissionId);
      onToast("success", action === "revoke" ? "Link revoked" : "Link resent");
    } catch (err) {
      const message = err instanceof Error ? err.message : `Failed to ${action} link`;
      setActionError(message);
      onToast("danger", "Link action failed", message);
    } finally {
      setActionBusy("");
      setRevokeTarget(null);
    }
  };

  const download = async (attachmentId: string, fileName: string) => {
    setActionError("");
    try {
      const base = process.env.NEXT_PUBLIC_API_BASE || "/api/backend";
      const response = await fetch(`${base}/admin/gd-intake/attachments/${encodeURIComponent(attachmentId)}`, {
        headers: { Authorization: `Bearer ${token}` },
        cache: "no-store",
      });
      if (!response.ok) throw new Error(`Download failed (${response.status})`);
      const blob = await response.blob();
      const url = URL.createObjectURL(blob);
      const anchor = document.createElement("a");
      anchor.href = url;
      anchor.download = fileName || "gd-attachment";
      document.body.appendChild(anchor);
      anchor.click();
      anchor.remove();
      URL.revokeObjectURL(url);
    } catch (err) {
      setActionError(err instanceof Error ? err.message : "Failed to download attachment");
    }
  };

  const links = data.links ?? [];
  const activeLinks = links.filter((link) => !link.revoked_at && link.status !== "revoked");

  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Investigate"
        title="GD intake"
        description="Reporter submissions, SMS link delivery, final PDFs, and attachment review. Treat reporter data as sensitive."
        actions={
          <button type="button" className="btn-soft" onClick={onRefresh} disabled={loading}>
            {loading ? <Spinner /> : <RefreshCw className="h-4 w-4" />}
            Refresh
          </button>
        }
      />

      {error && (
        <p className="rounded-xl border border-danger/25 bg-danger-soft px-4 py-3 text-sm text-danger-fg">
          {error}
        </p>
      )}

      <div className="grid gap-3 sm:grid-cols-3">
        <div className="panel p-4">
          <p className="g-label">Submissions</p>
          <p className="mt-1 text-2xl font-semibold text-ink">{data.submissions.length}</p>
          <p className="mt-0.5 text-xs text-muted">{filtered.length} visible</p>
        </div>
        <div className="panel p-4">
          <p className="g-label">Active links</p>
          <p className="mt-1 text-2xl font-semibold text-ink">{activeLinks.length}</p>
          <p className="mt-0.5 text-xs text-muted">Public form and final PDF access</p>
        </div>
        <div className="panel p-4">
          <p className="g-label">Actionable</p>
          <p className="mt-1 text-2xl font-semibold text-ink">
            {data.submissions.filter((submission) => ["failed", "submitted", "processing"].includes(submission.status)).length}
          </p>
          <p className="mt-0.5 text-xs text-muted">Failed, new, or still processing</p>
        </div>
      </div>

      <div className="grid gap-4 xl:grid-cols-[minmax(20rem,0.8fr)_minmax(0,1.4fr)]">
        <section className="panel overflow-hidden">
          <div className="space-y-2 border-b border-line p-3">
            <div className="relative">
              <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted" />
              <input className="field pl-9" placeholder="Search reporter, incident, district…" value={query} onChange={(event) => setQuery(event.target.value)} />
            </div>
            <select className="field h-9" value={filter} onChange={(event) => setFilter(event.target.value)}>
              <option value="all">All statuses</option>
              {[...new Set(data.submissions.map((submission) => submission.status))].map((status) => (
                <option key={status} value={status}>
                  {humanize(status)}
                </option>
              ))}
            </select>
          </div>
          <div className="max-h-[calc(100vh-19rem)] divide-y divide-line overflow-y-auto thin-scrollbar">
            {filtered.length === 0 ? (
              <EmptyState icon={<FileText className="h-5 w-5" />} title="No submissions" description="Reporter intake forms appear here after submission." />
            ) : (
              filtered.map((submission) => (
                <button
                  key={submission.id}
                  type="button"
                  onClick={() => load(submission.id)}
                  className={classNames(
                    "w-full px-4 py-3 text-left transition",
                    selected?.id === submission.id ? "bg-brand-soft/60" : "hover:bg-subtle"
                  )}
                >
                  <div className="flex flex-wrap items-center gap-1.5">
                    <span className="text-sm font-medium text-ink">{submission.reporter_name || "Unnamed reporter"}</span>
                    <Badge className={statusTone(submission.status)}>{humanize(submission.status)}</Badge>
                  </div>
                  <p className="mt-0.5 truncate text-xs text-muted">
                    {submission.reporter_phone_masked || "No phone"} · {submission.device_brand || "Unknown brand"} {submission.device_model || ""}
                  </p>
                  <p className="mt-1 truncate text-xs text-muted">
                    {submission.district || "District unknown"} · {submission.thana || "Thana unknown"} · {relativeTime(submission.submitted_at)}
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
                title={detailLoading ? "Loading submission…" : "Select a submission"}
                description="Review reporter details, delivery state, extracted facts, attachments, and the final PDF."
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
                    Back to submissions
                  </button>
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <div className="flex flex-wrap items-center gap-2">
                        <h2 className="text-lg font-semibold text-ink">{selected.reporter_name || "Unnamed reporter"}</h2>
                        <Badge className={statusTone(selected.status)}>{humanize(selected.status)}</Badge>
                        {selected.processing_error && <Badge className={severityTone("critical")}>Processing error</Badge>}
                      </div>
                      <p className="mt-1 flex flex-wrap gap-x-3 gap-y-1 text-xs text-muted">
                        <span className="inline-flex items-center gap-1">
                          <Phone className="h-3.5 w-3.5" />
                          {selected.reporter_phone_masked || "No phone"}
                        </span>
                        <span className="inline-flex items-center gap-1">
                          <FileText className="h-3.5 w-3.5" />
                          Incident {selected.incident_id.slice(0, 8)}
                        </span>
                        <span>Submitted {formatDateTime(selected.submitted_at)}</span>
                      </p>
                    </div>
                    {isAdmin && (
                      <div className="flex flex-wrap gap-1.5">
                        <button
                          type="button"
                          className="btn-soft"
                          onClick={() =>
                            runAction(
                              "Retry finalization",
                              `/admin/gd-intake/submissions/${encodeURIComponent(selected.id)}/finalize`,
                              "Finalization retried"
                            )
                          }
                          disabled={Boolean(actionBusy)}
                        >
                          {actionBusy === "Retry finalization" ? <Spinner /> : <RefreshCw className="h-4 w-4" />}
                          Retry final
                        </button>
                        <button
                          type="button"
                          className="btn-ghost"
                          onClick={() =>
                            runAction(
                              "Resend final PDF",
                              `/admin/gd-intake/submissions/${encodeURIComponent(selected.id)}/resend-final`,
                              "Final PDF link resent by SMS"
                            )
                          }
                          disabled={Boolean(actionBusy)}
                        >
                          <MessageSquare className="h-4 w-4" />
                          Resend final SMS
                        </button>
                      </div>
                    )}
                  </div>
                  {actionError && <p className="mt-2 rounded-lg border border-danger/25 bg-danger-soft px-3 py-2 text-xs text-danger-fg">{actionError}</p>}
                </div>

                <div className="grid gap-px bg-line sm:grid-cols-2 lg:grid-cols-3">
                  {[
                    ["Occurred", selected.occurred_at ? formatDateTime(selected.occurred_at) : "Not provided"],
                    ["Location", selected.location_label || "Not provided"],
                    ["District / Thana", `${selected.district || "—"} / ${selected.thana || "—"}`],
                    ["Device", `${selected.device_brand || ""} ${selected.device_model || ""}`.trim() || "Not provided"],
                    ["IMEI", selected.imei_masked || "Not provided"],
                    ["Existing GD", selected.already_filed_gd ? `${selected.gd_number || "Filed"} · ${selected.gd_date || ""}` : "No"],
                  ].map(([label, value]) => (
                    <div key={label} className="bg-surface px-4 py-2.5">
                      <p className="g-label">{label}</p>
                      <p className="mt-0.5 text-xs text-ink">{value}</p>
                    </div>
                  ))}
                </div>

                <div className="space-y-4 p-4">
                  <div>
                    <p className="g-label mb-1">Reporter narrative</p>
                    <p className="whitespace-pre-wrap rounded-xl border border-line bg-subtle p-3 text-sm leading-6 text-ink">
                      {selected.narrative || "No narrative submitted."}
                    </p>
                  </div>

                  <div>
                    <p className="g-label mb-1.5">Delivery links</p>
                    {selected.links.length === 0 ? (
                      <p className="text-xs text-muted">No delivery links attached.</p>
                    ) : (
                      <div className="space-y-2">
                        {selected.links.map((link) => (
                          <div key={link.id} className="flex flex-wrap items-center gap-2 rounded-lg border border-line bg-surface px-3 py-2">
                            <Link2 className="h-4 w-4 shrink-0 text-muted" />
                            <div className="min-w-0 flex-1">
                              <p className="text-xs font-medium text-ink">
                                {humanize(link.channel)} · {humanize(link.recipient_kind)} · {link.recipient_masked || "masked"}
                              </p>
                              <p className="text-xs text-muted">
                                {humanize(link.status)} · {link.delivery_via || "unknown delivery"} · expires {formatDateTime(link.expires_at)}
                                {link.opened_at ? ` · opened ${relativeTime(link.opened_at)}` : ""}
                              </p>
                            </div>
                            <Badge className={statusTone(link.status)}>{humanize(link.status)}</Badge>
                            {isAdmin && !link.revoked_at && (
                              <div className="flex gap-1">
                                <button
                                  type="button"
                                  className="btn-ghost h-7 px-2 text-xs"
                                  onClick={() => linkAction(link.id, "resend", selected.id)}
                                  disabled={Boolean(actionBusy)}
                                >
                                  Resend
                                </button>
                                <button
                                  type="button"
                                  className="btn-ghost h-7 px-2 text-xs text-danger-fg"
                                  onClick={() => setRevokeTarget({ linkId: link.id, submissionId: selected.id })}
                                  disabled={Boolean(actionBusy)}
                                >
                                  Revoke
                                </button>
                              </div>
                            )}
                          </div>
                        ))}
                      </div>
                    )}
                  </div>

                  <div className="grid gap-3 lg:grid-cols-2">
                    <div>
                      <p className="g-label mb-1.5">Attachments</p>
                      {selected.attachments.length === 0 ? (
                        <p className="text-xs text-muted">No attachments.</p>
                      ) : (
                        <div className="space-y-1.5">
                          {selected.attachments.map((attachment) => (
                            <div key={attachment.id} className="flex items-center gap-2 rounded-lg border border-line bg-surface px-2.5 py-2">
                              <FileText className="h-4 w-4 shrink-0 text-muted" />
                              <div className="min-w-0 flex-1">
                                <p className="truncate text-xs font-medium text-ink">{attachment.file_name}</p>
                                <p className="text-xs text-muted">
                                  {humanize(attachment.kind)} · {(attachment.size_bytes / 1024).toFixed(0)} KB
                                </p>
                              </div>
                              <button
                                type="button"
                                className="btn-ghost h-7 px-2"
                                onClick={() => download(attachment.id, attachment.file_name)}
                                aria-label={`Download ${attachment.file_name}`}
                              >
                                <Download className="h-3.5 w-3.5" />
                              </button>
                            </div>
                          ))}
                        </div>
                      )}
                    </div>
                    <div>
                      <p className="g-label mb-1.5">Messages</p>
                      {selected.messages.length === 0 ? (
                        <p className="text-xs text-muted">No delivery attempts.</p>
                      ) : (
                        <div className="space-y-1.5">
                          {selected.messages.map((message) => (
                            <div key={message.id} className="rounded-lg border border-line bg-surface px-2.5 py-2">
                              <div className="flex items-center justify-between gap-2">
                                <p className="text-xs font-medium text-ink">
                                  {humanize(message.kind)} · {message.provider || "provider unknown"}
                                </p>
                                <Badge className={statusTone(message.status)}>{humanize(message.status)}</Badge>
                              </div>
                              <p className="mt-0.5 text-xs text-muted">
                                {message.recipient_masked || "masked"} · {relativeTime(message.created_at)}
                              </p>
                              {message.error && <p className="mt-0.5 text-xs text-danger-fg">{message.error}</p>}
                            </div>
                          ))}
                        </div>
                      )}
                    </div>
                  </div>

                  {selected.processing_error && (
                    <div className="flex items-start gap-2 rounded-lg border border-danger/25 bg-danger-soft px-3 py-2 text-xs text-danger-fg">
                      <ShieldAlert className="mt-0.5 h-4 w-4 shrink-0" />
                      {selected.processing_error}
                    </div>
                  )}

                  <div className="flex flex-wrap gap-2 border-t border-line pt-3">
                    <button type="button" className="btn-ghost" onClick={() => navigator.clipboard.writeText(selected.incident_id)}>
                      <CheckCircle2 className="h-4 w-4" />
                      Copy incident ID
                    </button>
                  </div>
                </div>
              </div>

              <div className="panel p-4">
                <p className="flex items-center gap-2 text-sm font-semibold text-ink">
                  <User className="h-4 w-4" />
                  Privacy handling
                </p>
                <p className="mt-1 text-xs leading-5 text-muted">
                  Reporter phone numbers, NID state, and attachments are sensitive. Do not copy them into external chat,
                  screenshots, or public AI tools. All admin actions are audited.
                </p>
              </div>
            </section>
          )}
        </div>
      </div>

      <ConfirmDialog
        open={Boolean(revokeTarget)}
        onClose={() => {
          if (!actionBusy) setRevokeTarget(null);
        }}
        title="Revoke intake link?"
        description="The public form and final PDF will stop working immediately. The reporter may need a new link."
        confirmLabel="Revoke link"
        tone="danger"
        busy={Boolean(actionBusy)}
        onConfirm={() => {
          if (revokeTarget) {
            void linkAction(revokeTarget.linkId, "revoke", revokeTarget.submissionId);
          }
        }}
      />
    </div>
  );
}
