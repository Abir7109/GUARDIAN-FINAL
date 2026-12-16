"use client";

import React, { useMemo, useState } from "react";
import { ChevronDown, ChevronRight, FileSearch, Search, ShieldCheck } from "lucide-react";
import type { AuditLogEntry } from "@/lib/api";
import { classNames, formatDateTime, humanize, relativeTime, severityTone } from "@/lib/admin-ui";
import { Badge, EmptyState, PageHeader } from "@/components/admin/ui";

function actionTone(action: string) {
  if (action.includes("delete") || action.includes("block") || action.includes("failed")) return severityTone("critical");
  if (action.includes("create") || action.includes("send") || action.includes("publish")) return severityTone("success");
  if (action.includes("visit") || action.includes("view")) return severityTone("warning");
  return severityTone("info");
}

export default function AuditWorkspace({ auditLogs }: { auditLogs: AuditLogEntry[] }) {
  const [query, setQuery] = useState("");
  const [actionFilter, setActionFilter] = useState("all");
  const [expanded, setExpanded] = useState<string | null>(null);

  const actionTypes = useMemo(
    () => [...new Set(auditLogs.map((entry) => entry.action))].sort(),
    [auditLogs]
  );

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase();
    return auditLogs
      .filter((entry) => actionFilter === "all" || entry.action === actionFilter)
      .filter((entry) => {
        if (!needle) return true;
        return [entry.actor_email, entry.actor_role, entry.action, entry.resource_type, entry.resource_id, JSON.stringify(entry.details)]
          .filter(Boolean)
          .join(" ")
          .toLowerCase()
          .includes(needle);
      })
      .sort((a, b) => new Date(b.created_at).getTime() - new Date(a.created_at).getTime());
  }, [auditLogs, actionFilter, query]);

  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Administration"
        title="Audit log"
        description="Security and administrator activity. Entries are read-only and retained by backend policy."
        actions={<Badge>{auditLogs.length} entries</Badge>}
      />

      <section className="panel overflow-hidden">
        <div className="flex flex-wrap items-center gap-2 border-b border-line p-3">
          <div className="relative min-w-[14rem] flex-1">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted" />
            <input className="field pl-9" placeholder="Search actor, action, resource…" value={query} onChange={(event) => setQuery(event.target.value)} />
          </div>
          <select className="field h-9 w-auto" value={actionFilter} onChange={(event) => setActionFilter(event.target.value)}>
            <option value="all">All actions</option>
            {actionTypes.map((action) => (
              <option key={action} value={action}>
                {action}
              </option>
            ))}
          </select>
        </div>

        {filtered.length === 0 ? (
          <EmptyState icon={<FileSearch className="h-5 w-5" />} title="No audit entries match" description="Change the filters or search terms." />
        ) : (
          <div className="divide-y divide-line">
            {filtered.map((entry) => {
              const open = expanded === entry.id;
              return (
                <div key={entry.id}>
                  <button
                    type="button"
                    onClick={() => setExpanded(open ? null : entry.id)}
                    className="flex w-full items-start gap-3 px-4 py-3 text-left transition hover:bg-subtle"
                  >
                    <span className="mt-0.5 grid h-8 w-8 shrink-0 place-items-center rounded-lg bg-subtle text-muted">
                      <ShieldCheck className="h-4 w-4" />
                    </span>
                    <span className="min-w-0 flex-1">
                      <span className="flex flex-wrap items-center gap-1.5">
                        <span className="text-sm font-medium text-ink">{humanize(entry.action)}</span>
                        <Badge className={actionTone(entry.action)}>{entry.actor_role || "system"}</Badge>
                      </span>
                      <span className="mt-0.5 block truncate text-xs text-muted">
                        {entry.actor_email || entry.actor_user_id || "system"} · {humanize(entry.resource_type)} {entry.resource_id ? `· ${entry.resource_id}` : ""}
                      </span>
                    </span>
                    <span className="shrink-0 text-right">
                      <span className="block text-xs text-muted">{relativeTime(entry.created_at)}</span>
                      <span className="block text-xs text-muted">{formatDateTime(entry.created_at)}</span>
                    </span>
                    {open ? <ChevronDown className="mt-1 h-4 w-4 shrink-0 text-muted" /> : <ChevronRight className="mt-1 h-4 w-4 shrink-0 text-muted" />}
                  </button>
                  {open && (
                    <div className="border-t border-line bg-subtle/60 px-4 py-3">
                      <p className="g-label mb-1">Details</p>
                      <pre className={classNames("overflow-auto rounded-lg border border-line bg-surface p-3 text-xs leading-5 text-ink thin-scrollbar")}>
                        {JSON.stringify(entry.details ?? {}, null, 2)}
                      </pre>
                      <div className="mt-2 grid gap-1 text-xs text-muted sm:grid-cols-3">
                        <span>Actor ID: {entry.actor_user_id || "system"}</span>
                        <span>Resource: {entry.resource_type}/{entry.resource_id || "—"}</span>
                        <span>Entry: {entry.id}</span>
                      </div>
                    </div>
                  )}
                </div>
              );
            })}
          </div>
        )}
      </section>

      <section className="panel p-4">
        <p className="text-sm font-semibold text-ink">What is recorded</p>
        <p className="mt-1 text-xs leading-5 text-muted">
          Admin visits, reviews, user and device changes, Guard commands, release publishing, notifications, knowledge changes,
          and AI actions are recorded with actor, role, resource, and structured details. Do not put secrets or unnecessary
          personal data into reason fields.
        </p>
      </section>
    </div>
  );
}
