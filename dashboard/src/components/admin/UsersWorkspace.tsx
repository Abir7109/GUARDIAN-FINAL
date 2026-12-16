"use client";

import React, { useMemo, useState } from "react";
import { Ban, CheckCircle2, ChevronRight, Search, Shield, Trash2, UserCheck, Users } from "lucide-react";
import { apiFetch } from "@/lib/api";
import type { AdminUser } from "@/lib/api";
import { classNames, formatDateTime, humanize } from "@/lib/admin-ui";
import { Badge, ConfirmDialog, EmptyState, PageHeader, Spinner } from "@/components/admin/ui";

type Pending =
  | { kind: "block"; user: AdminUser }
  | { kind: "unblock"; user: AdminUser }
  | { kind: "role"; user: AdminUser; role: AdminUser["role"] }
  | { kind: "delete"; user: AdminUser };

export default function UsersWorkspace({
  token,
  users,
  currentEmail,
  onRefresh,
  onToast,
}: {
  token: string;
  users: AdminUser[];
  currentEmail?: string;
  onRefresh: () => Promise<void>;
  onToast: (tone: "success" | "danger" | "warning" | "info", title: string, message?: string) => void;
}) {
  const [query, setQuery] = useState("");
  const [roleFilter, setRoleFilter] = useState("all");
  const [pending, setPending] = useState<Pending | null>(null);
  const [reason, setReason] = useState("");
  const [busy, setBusy] = useState(false);
  const [error, setError] = useState("");

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase();
    return [...users]
      .filter((user) => roleFilter === "all" || user.role === roleFilter)
      .filter((user) =>
        needle
          ? [user.full_name, user.email, user.role, user.preferred_language].filter(Boolean).join(" ").toLowerCase().includes(needle)
          : true
      )
      .sort((a, b) => Number(a.is_active) - Number(b.is_active) || a.email.localeCompare(b.email));
  }, [users, query, roleFilter]);

  const counts = useMemo(
    () => ({
      total: users.length,
      admins: users.filter((user) => user.role === "admin").length,
      reviewers: users.filter((user) => user.role === "reviewer").length,
      blocked: users.filter((user) => !user.is_active).length,
    }),
    [users]
  );

  const close = () => {
    if (busy) return;
    setPending(null);
    setReason("");
    setError("");
  };

  const confirm = async (value: { typed: string; reason: string }) => {
    if (!pending || busy) return;
    setBusy(true);
    setError("");
    try {
      if (pending.kind === "block") {
        await apiFetch(
          `/admin/users/${pending.user.id}/block`,
          { method: "POST", body: JSON.stringify({ reason: value.reason.trim() }) },
          token
        );
        onToast("success", "User blocked", `${pending.user.email}. On-device Guard protection continues.`);
      } else if (pending.kind === "unblock") {
        await apiFetch(`/admin/users/${pending.user.id}/unblock`, { method: "POST" }, token);
        onToast("success", "User unblocked", pending.user.email);
      } else if (pending.kind === "role") {
        await apiFetch(
          `/admin/users/${pending.user.id}/role`,
          { method: "PATCH", body: JSON.stringify({ role: pending.role }) },
          token
        );
        onToast("success", "Role updated", `${pending.user.email} is now ${pending.role}.`);
      } else {
        await apiFetch(`/admin/users/${pending.user.id}`, { method: "DELETE" }, token);
        onToast("success", "User deleted", `${pending.user.email} was permanently deleted.`);
      }
      setPending(null);
      setReason("");
      await onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Action failed");
    } finally {
      setBusy(false);
    }
  };

  const title =
    pending?.kind === "block"
      ? `Block ${pending.user.email}?`
      : pending?.kind === "unblock"
        ? `Unblock ${pending.user.email}?`
        : pending?.kind === "role"
          ? `Change role for ${pending.user.email}?`
          : pending?.kind === "delete"
            ? `Delete ${pending.user.email}?`
            : "Confirm user action";

  const description =
    pending?.kind === "block"
      ? "The user is signed out and blocked from cloud sign-in. On-device Guard protection keeps running. The reason is stored in the audit log."
      : pending?.kind === "unblock"
        ? "Cloud access is restored. The user's devices and incidents are unchanged."
        : pending?.kind === "role"
          ? `This changes access from ${humanize(pending.user.role)} to ${humanize(pending.role)}. Administrator roles can control the Guard fleet and user accounts.`
          : pending?.kind === "delete"
            ? "This permanently removes the account and all incidents, contacts, devices, Guard events, captured photos, alerts, and notifications. This cannot be undone."
            : "";

  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Administration"
        title="Users and roles"
        description="Reviewer and administrator access. Blocking stops cloud sign-in but does not disable on-device Guard protection."
        actions={<Badge>{counts.blocked > 0 ? `${counts.blocked} blocked` : "All active"}</Badge>}
      />

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        {[
          { label: "Total accounts", value: counts.total, hint: "All registered users", Icon: Users },
          { label: "Administrators", value: counts.admins, hint: "Full operational access", Icon: Shield },
          { label: "Reviewers", value: counts.reviewers, hint: "Review and check-in access", Icon: UserCheck },
          { label: "Blocked", value: counts.blocked, hint: "Cloud sign-in revoked", Icon: Ban },
        ].map(({ label, value, hint, Icon }) => (
          <div key={label} className="panel p-4">
            <div className="flex items-start justify-between gap-2">
              <p className="g-label">{label}</p>
              <Icon className="h-4 w-4 text-muted" />
            </div>
            <p className="mt-1 text-2xl font-semibold text-ink">{value}</p>
            <p className="mt-0.5 text-xs text-muted">{hint}</p>
          </div>
        ))}
      </div>

      <section className="panel overflow-hidden">
        <div className="flex flex-wrap items-center gap-2 border-b border-line p-3">
          <div className="relative min-w-[14rem] flex-1">
            <Search className="pointer-events-none absolute left-3 top-1/2 h-4 w-4 -translate-y-1/2 text-muted" />
            <input className="field pl-9" placeholder="Search user or email…" value={query} onChange={(event) => setQuery(event.target.value)} />
          </div>
          <select className="field h-9 w-auto" value={roleFilter} onChange={(event) => setRoleFilter(event.target.value)}>
            <option value="all">All roles</option>
            <option value="admin">Administrators</option>
            <option value="reviewer">Reviewers</option>
            <option value="user">Users</option>
          </select>
        </div>

        {filtered.length === 0 ? (
          <EmptyState icon={<Users className="h-5 w-5" />} title="No users match" description="Change the filters or search terms." />
        ) : (
          <div className="divide-y divide-line">
            {filtered.map((user) => {
              const isSelf = Boolean(currentEmail && user.email === currentEmail);
              return (
                <div key={user.id} className="flex flex-wrap items-start gap-3 px-4 py-3">
                  <span
                    className={classNames(
                      "grid h-9 w-9 shrink-0 place-items-center rounded-full text-sm font-semibold",
                      user.is_active ? "bg-brand-soft text-brand-strong" : "bg-subtle text-muted"
                    )}
                  >
                    {(user.full_name || user.email).slice(0, 1).toUpperCase()}
                  </span>
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <p className="truncate text-sm font-medium text-ink">{user.full_name || "Unnamed user"}</p>
                      <Badge className={user.role === "admin" ? "border-brand/25 bg-brand-soft text-brand-strong" : ""}>{humanize(user.role)}</Badge>
                      {!user.is_active && <Badge className="border-danger/25 bg-danger-soft text-danger-fg">Blocked</Badge>}
                      {isSelf && <Badge>You</Badge>}
                    </div>
                    <p className="mt-0.5 truncate text-xs text-muted">{user.email}</p>
                    <p className="mt-0.5 text-xs text-muted">
                      Joined {formatDateTime(user.created_at)} · language {user.preferred_language.toUpperCase()}
                      {user.blocked_reason ? ` · blocked: ${user.blocked_reason}` : ""}
                    </p>
                  </div>

                  <div className="flex flex-wrap items-center gap-1.5">
                    <select
                      className="field h-8 w-auto min-w-[6.5rem] py-1 text-xs"
                      value={user.role}
                      onChange={(event) =>
                        setPending({ kind: "role", user, role: event.target.value as AdminUser["role"] })
                      }
                      disabled={isSelf}
                      aria-label={`Role for ${user.email}`}
                    >
                      <option value="admin">Admin</option>
                      <option value="reviewer">Reviewer</option>
                      <option value="user">User</option>
                    </select>
                    <button
                      type="button"
                      className={user.is_active ? "btn-ghost h-8 px-2 text-xs text-danger-fg" : "btn-ghost h-8 px-2 text-xs text-success-fg"}
                      onClick={() => setPending({ kind: user.is_active ? "block" : "unblock", user })}
                      disabled={isSelf}
                    >
                      {user.is_active ? <Ban className="h-3.5 w-3.5" /> : <CheckCircle2 className="h-3.5 w-3.5" />}
                      {user.is_active ? "Block" : "Unblock"}
                    </button>
                    <button
                      type="button"
                      className="btn-ghost h-8 px-2 text-xs text-danger-fg"
                      onClick={() => setPending({ kind: "delete", user })}
                      disabled={isSelf}
                      title={isSelf ? "You cannot delete your own account" : "Delete user"}
                    >
                      <Trash2 className="h-3.5 w-3.5" />
                    </button>
                    <ChevronRight className="h-3.5 w-3.5 text-muted" />
                  </div>
                </div>
              );
            })}
          </div>
        )}
      </section>

      <ConfirmDialog
        open={Boolean(pending)}
        onClose={close}
        title={title}
        description={description}
        confirmLabel={
          pending?.kind === "block"
            ? "Block user"
            : pending?.kind === "unblock"
              ? "Unblock user"
              : pending?.kind === "role"
                ? "Change role"
                : "Delete permanently"
        }
        tone={pending?.kind === "unblock" || pending?.kind === "role" ? "brand" : "danger"}
        reasonRequired={pending?.kind === "block"}
        initialReason={reason}
        requireText={pending?.kind === "delete" ? `DELETE ${pending.user.email}` : undefined}
        requireHint={pending?.kind === "delete" ? `Type DELETE ${pending.user.email} to confirm` : undefined}
        busy={busy}
        error={error}
        onConfirm={(value) => {
          setReason(value.reason);
          void confirm(value);
        }}
      />
    </div>
  );
}
