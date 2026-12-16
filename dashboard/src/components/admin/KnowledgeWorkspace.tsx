"use client";

import React, { useMemo, useState } from "react";
import {
  BookOpen,
  Database,
  ExternalLink,
  FilePlus2,
  RefreshCw,
  Search,
  ShieldCheck,
  ToggleLeft,
  ToggleRight,
} from "lucide-react";
import { apiFetch } from "@/lib/api";
import type { KnowledgeDoc } from "@/lib/api";
import { classNames, formatDateTime, humanize, severityTone } from "@/lib/admin-ui";
import { Badge, EmptyState, PageHeader, Spinner } from "@/components/admin/ui";

export default function KnowledgeWorkspace({
  token,
  docs,
  isAdmin,
  onRefresh,
  onToast,
}: {
  token: string;
  docs: KnowledgeDoc[];
  isAdmin: boolean;
  onRefresh: () => Promise<void>;
  onToast: (tone: "success" | "danger" | "warning" | "info", title: string, message?: string) => void;
}) {
  const [query, setQuery] = useState("");
  const [showForm, setShowForm] = useState(false);
  const [busy, setBusy] = useState("");
  const [error, setError] = useState("");
  const [form, setForm] = useState({
    id: "",
    title: "",
    publisher: "",
    source_url: "",
    content: "",
  });

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase();
    return docs
      .filter((doc) =>
        needle ? [doc.title, doc.publisher, doc.id, doc.jurisdiction].filter(Boolean).join(" ").toLowerCase().includes(needle) : true
      )
      .sort((a, b) => Number(b.is_active) - Number(a.is_active) || a.title.localeCompare(b.title));
  }, [docs, query]);

  const act = async (key: string, path: string, success: string) => {
    setBusy(key);
    setError("");
    try {
      await apiFetch(path, { method: "POST" }, token);
      onToast("success", success);
      await onRefresh();
    } catch (err) {
      const message = err instanceof Error ? err.message : "Knowledge action failed";
      setError(message);
      onToast("danger", "Knowledge action failed", message);
    } finally {
      setBusy("");
    }
  };

  const addDocument = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!form.id.trim() || !form.title.trim() || !form.publisher.trim() || !form.content.trim()) {
      setError("ID, title, publisher, and content are required.");
      return;
    }
    setBusy("add");
    setError("");
    try {
      await apiFetch(
        "/admin/knowledge",
        {
          method: "POST",
          body: JSON.stringify({
            id: form.id.trim(),
            title: form.title.trim(),
            publisher: form.publisher.trim(),
            source_url: form.source_url.trim(),
            last_verified: new Date().toISOString().slice(0, 10),
            language: "bilingual",
            jurisdiction: "BD",
            content: form.content.trim(),
          }),
        },
        token
      );
      setForm({ id: "", title: "", publisher: "", source_url: "", content: "" });
      setShowForm(false);
      onToast("success", "Knowledge document added");
      await onRefresh();
    } catch (err) {
      const message = err instanceof Error ? err.message : "Failed to add document";
      setError(message);
      onToast("danger", "Add failed", message);
    } finally {
      setBusy("");
    }
  };

  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Administration"
        title="Knowledge base"
        description="Verified Bangladesh sources used for grounded AI answers. Keep documents verified and active only when accurate."
        actions={
          isAdmin ? (
            <button type="button" className="btn-primary" onClick={() => setShowForm((current) => !current)}>
              <FilePlus2 className="h-4 w-4" />
              {showForm ? "Close form" : "Add document"}
            </button>
          ) : (
            <Badge>Read-only access</Badge>
          )
        }
      />

      {error && <p className="rounded-xl border border-danger/25 bg-danger-soft px-4 py-3 text-sm text-danger-fg">{error}</p>}

      {isAdmin && showForm && (
        <form onSubmit={addDocument} className="panel space-y-3 p-4">
          <div>
            <h2 className="text-sm font-semibold text-ink">New verified source</h2>
            <p className="mt-0.5 text-xs text-muted">Use a stable ID, the official publisher, and the actual source URL.</p>
          </div>
          <div className="grid gap-3 sm:grid-cols-2">
            <label className="text-sm font-medium text-ink">
              Document ID
              <input className="field mt-1 font-mono" placeholder="bd-gd-act-2013" value={form.id} onChange={(event) => setForm((current) => ({ ...current, id: event.target.value }))} />
            </label>
            <label className="text-sm font-medium text-ink">
              Title
              <input className="field mt-1" value={form.title} onChange={(event) => setForm((current) => ({ ...current, title: event.target.value }))} />
            </label>
            <label className="text-sm font-medium text-ink">
              Publisher
              <input className="field mt-1" value={form.publisher} onChange={(event) => setForm((current) => ({ ...current, publisher: event.target.value }))} />
            </label>
            <label className="text-sm font-medium text-ink">
              Source URL
              <input className="field mt-1" type="url" placeholder="https://…" value={form.source_url} onChange={(event) => setForm((current) => ({ ...current, source_url: event.target.value }))} />
            </label>
          </div>
          <label className="block text-sm font-medium text-ink">
            Content
            <textarea className="field mt-1" rows={7} value={form.content} onChange={(event) => setForm((current) => ({ ...current, content: event.target.value }))} placeholder="Verified text used for retrieval and citations." />
          </label>
          <div className="flex justify-end gap-2">
            <button type="button" className="btn-ghost" onClick={() => setShowForm(false)}>Cancel</button>
            <button type="submit" className="btn-primary" disabled={busy === "add"}>
              {busy === "add" ? <Spinner /> : <BookOpen className="h-4 w-4" />}
              {busy === "add" ? "Adding…" : "Add document"}
            </button>
          </div>
        </form>
      )}

      <div className="grid gap-3 sm:grid-cols-3">
        <div className="panel p-4">
          <p className="g-label">Documents</p>
          <p className="mt-1 text-2xl font-semibold text-ink">{docs.length}</p>
        </div>
        <div className="panel p-4">
          <p className="g-label">Active</p>
          <p className="mt-1 text-2xl font-semibold text-ink">{docs.filter((doc) => doc.is_active).length}</p>
        </div>
        <div className="panel p-4">
          <p className="g-label">Verified this year</p>
          <p className="mt-1 text-2xl font-semibold text-ink">
            {docs.filter((doc) => new Date(doc.last_verified).getFullYear() === new Date().getFullYear()).length}
          </p>
        </div>
      </div>

      <section className="panel overflow-hidden">
        <div className="border-b border-line p-3">
          <div className="relative">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted" />
            <input className="field pl-9" placeholder="Search title, publisher, ID…" value={query} onChange={(event) => setQuery(event.target.value)} />
          </div>
        </div>
        {filtered.length === 0 ? (
          <EmptyState icon={<Database className="h-5 w-5" />} title="No knowledge documents" description="Add a verified source to ground AI answers." />
        ) : (
          <div className="divide-y divide-line">
            {filtered.map((doc) => (
              <div key={doc.id} className="flex flex-wrap items-start gap-3 px-4 py-3">
                <span className={classNames("mt-0.5 grid h-9 w-9 shrink-0 place-items-center rounded-xl", doc.is_active ? "bg-brand-soft text-brand-strong" : "bg-subtle text-muted")}>
                  <BookOpen className="h-4 w-4" />
                </span>
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <p className="text-sm font-medium text-ink">{doc.title}</p>
                    <Badge className={doc.is_active ? severityTone("success") : ""}>{doc.is_active ? "Active" : "Inactive"}</Badge>
                    <Badge>{humanize(doc.trust_level)}</Badge>
                  </div>
                  <p className="mt-0.5 text-xs text-muted">
                    {doc.publisher} · {doc.jurisdiction} · {doc.language} · verified {formatDateTime(doc.last_verified)}
                  </p>
                  <p className="mt-0.5 font-mono text-xs text-muted">{doc.id}</p>
                </div>
                <div className="flex flex-wrap items-center gap-1">
                  {doc.source_url && (
                    <a href={doc.source_url} target="_blank" rel="noreferrer" className="btn-ghost h-8 px-2 text-xs">
                      <ExternalLink className="h-3.5 w-3.5" />
                      Source
                    </a>
                  )}
                  {isAdmin && (
                    <>
                      <button
                        type="button"
                        className="btn-ghost h-8 px-2 text-xs"
                        onClick={() => act(`toggle:${doc.id}`, `/admin/knowledge/${doc.id}/toggle`, `${doc.is_active ? "Deactivated" : "Activated"} ${doc.title}.`)}
                        disabled={Boolean(busy)}
                      >
                        {doc.is_active ? <ToggleRight className="h-4 w-4" /> : <ToggleLeft className="h-4 w-4" />}
                        {doc.is_active ? "Deactivate" : "Activate"}
                      </button>
                      <button
                        type="button"
                        className="btn-ghost h-8 px-2 text-xs"
                        onClick={() => act(`reindex:${doc.id}`, `/admin/knowledge/${doc.id}/reindex`, `Re-indexed ${doc.title}.`)}
                        disabled={Boolean(busy)}
                      >
                        <RefreshCw className={classNames("h-3.5 w-3.5", busy === `reindex:${doc.id}` && "animate-spin")} />
                        Re-index
                      </button>
                    </>
                  )}
                </div>
              </div>
            ))}
          </div>
        )}
      </section>

      <section className="panel flex flex-wrap items-start gap-3 p-4">
        <span className="grid h-9 w-9 place-items-center rounded-xl bg-warning-soft text-warning-fg">
          <ShieldCheck className="h-4 w-4" />
        </span>
        <div>
          <p className="text-sm font-semibold text-ink">Grounding policy</p>
          <p className="mt-0.5 max-w-3xl text-xs leading-5 text-muted">
            Deactivating a document removes it from retrieval without deleting the record. Re-index after content changes
            so citations stay accurate. AI answers without sufficient sources must show evidence limits.
          </p>
        </div>
      </section>
    </div>
  );
}
