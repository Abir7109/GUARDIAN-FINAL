"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import {
  Activity,
  Ban,
  CheckCircle2,
  Clock3,
  MonitorSmartphone,
  Search,
  Shield,
  Trash2,
  UserCheck,
  Users,
} from "lucide-react";
import { apiFetch } from "@/lib/api";
import type { AdminUser, AdminUserUsage } from "@/lib/api";
import {
  classNames,
  formatDateTime,
  formatDuration,
  humanize,
  relativeTime,
} from "@/lib/admin-ui";
import {
  Badge,
  ConfirmDialog,
  Drawer,
  EmptyState,
  PageHeader,
  Progress,
  Spinner,
  StatCard,
} from "@/components/admin/ui";

type Pending =
  | { kind: "block"; user: AdminUser }
  | { kind: "unblock"; user: AdminUser }
  | { kind: "role"; user: AdminUser; role: AdminUser["role"] }
  | { kind: "delete"; user: AdminUser };

const USAGE_PERIODS = [7, 30, 90] as const;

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

  const [detailUser, setDetailUser] = useState<AdminUser | null>(null);
  const [usageDays, setUsageDays] = useState<number>(7);
  const [usage, setUsage] = useState<AdminUserUsage | null>(null);
  const [usageBusy, setUsageBusy] = useState(false);
  const [usageError, setUsageError] = useState("");
  const [usageNonce, setUsageNonce] = useState(0);
  const usageSeqRef = useRef(0);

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

  useEffect(() => {
    if (!detailUser) {
      usageSeqRef.current += 1;
      setUsage(null);
      setUsageBusy(false);
      setUsageError("");
      return;
    }
    const seq = ++usageSeqRef.current;
    setUsage(null);
    setUsageBusy(true);
    setUsageError("");
    void apiFetch<AdminUserUsage>(
      `/admin/users/${encodeURIComponent(detailUser.id)}/usage?days=${usageDays}`,
      {},
      token
    )
      .then((response) => {
        if (seq === usageSeqRef.current) setUsage(response);
      })
      .catch((err) => {
        if (seq === usageSeqRef.current) {
          setUsageError(err instanceof Error ? err.message : "Could not load user activity");
        }
      })
      .finally(() => {
        if (seq === usageSeqRef.current) setUsageBusy(false);
      });
  }, [detailUser?.id, usageDays, usageNonce, token]);

  const closeDetail = () => {
    usageSeqRef.current += 1;
    setDetailUser(null);
    setUsage(null);
    setUsageBusy(false);
    setUsageError("");
  };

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

  const usageTotals = useMemo(() => {
    if (!usage) return null;
    const totalEvents = Object.values(usage.event_counts).reduce((sum, value) => sum + value, 0);
    return {
      totalEvents,
      screenViews: usage.event_counts.screen_view ?? 0,
      devices: usage.devices.length,
    };
  }, [usage]);

  const topScreenMax = Math.max(1, ...(usage?.top_screens.map((screen) => screen.count) ?? [0]));

  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Administration"
        title="Users and roles"
        description="Reviewer and administrator access, with per-user app activity. Blocking stops cloud sign-in but does not disable on-device Guard protection."
        actions={<Badge>{counts.blocked > 0 ? `${counts.blocked} blocked` : "All active"}</Badge>}
      />

      <div className="grid grid-cols-2 gap-3 xl:grid-cols-4">
        <StatCard label="Total accounts" value={counts.total} hint="All registered users" icon={<Users className="h-4 w-4" />} />
        <StatCard label="Administrators" value={counts.admins} hint="Full operational access" icon={<Shield className="h-4 w-4" />} />
        <StatCard label="Reviewers" value={counts.reviewers} hint="Review and check-in access" icon={<UserCheck className="h-4 w-4" />} />
        <StatCard
          label="Blocked"
          value={counts.blocked}
          hint="Cloud sign-in revoked"
          icon={<Ban className="h-4 w-4" />}
          tone={counts.blocked > 0 ? "danger" : "default"}
        />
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
          <span className="px-1 text-xs tabular text-muted">{filtered.length} shown</span>
        </div>

        {filtered.length === 0 ? (
          <EmptyState icon={<Users className="h-5 w-5" />} title="No users match" description="Change the filters or search terms." />
        ) : (
          <div>
            <div className="hidden grid-cols-[minmax(0,1.8fr)_170px_150px_auto] items-center gap-4 border-b border-line bg-subtle/60 px-4 py-2 text-xs font-semibold uppercase tracking-[0.08em] text-muted md:grid">
              <span>User</span>
              <span>Access</span>
              <span>Joined</span>
              <span className="text-right">Actions</span>
            </div>
            <div className="divide-y divide-line">
              {filtered.map((user) => {
                const isSelf = Boolean(currentEmail && user.email === currentEmail);
                return (
                  <div
                    key={user.id}
                    className="grid gap-3 px-4 py-3 transition hover:bg-subtle/35 md:grid-cols-[minmax(0,1.8fr)_170px_150px_auto] md:items-center md:gap-4"
                  >
                    <div className="flex min-w-0 items-start gap-3">
                      <span
                        className={classNames(
                          "grid h-9 w-9 shrink-0 place-items-center rounded-full text-sm font-semibold",
                          user.is_active ? "bg-brand-soft text-brand-strong" : "bg-subtle text-muted"
                        )}
                      >
                        {(user.full_name || user.email).slice(0, 1).toUpperCase()}
                      </span>
                      <div className="min-w-0">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <p className="truncate text-sm font-medium text-ink">{user.full_name || "Unnamed user"}</p>
                          <Badge className={user.role === "admin" ? "border-brand/25 bg-brand-soft text-brand-strong" : ""}>{humanize(user.role)}</Badge>
                          {!user.is_active && <Badge className="border-danger/25 bg-danger-soft text-danger-fg">Blocked</Badge>}
                          {isSelf && <Badge>You</Badge>}
                        </div>
                        <p className="mt-0.5 truncate text-xs text-muted">{user.email}</p>
                        {user.blocked_reason && <p className="mt-0.5 truncate text-xs text-danger-fg">Blocked: {user.blocked_reason}</p>}
                      </div>
                    </div>

                    <div className="flex flex-wrap items-center gap-1.5 md:block">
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
                    </div>

                    <div className="text-xs text-muted">
                      <p>{formatDateTime(user.created_at)}</p>
                      <p className="mt-0.5 uppercase tracking-wide">Language {user.preferred_language}</p>
                    </div>

                    <div className="flex flex-wrap items-center justify-end gap-1.5">
                      <button
                        type="button"
                        className="btn-ghost h-8 px-2 text-xs"
                        onClick={() => {
                          setUsageDays(7);
                          setUsageNonce((current) => current + 1);
                          setDetailUser(user);
                        }}
                        title={`View app activity for ${user.email}`}
                      >
                        <Activity className="h-3.5 w-3.5" />
                        Activity
                      </button>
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
                        aria-label={`Delete ${user.email}`}
                        title={isSelf ? "You cannot delete your own account" : "Delete user"}
                      >
                        <Trash2 className="h-3.5 w-3.5" />
                        <span className="hidden xl:inline">Delete</span>
                      </button>
                    </div>
                  </div>
                );
              })}
            </div>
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

      <Drawer
        open={Boolean(detailUser)}
        onClose={closeDetail}
        title={detailUser ? detailUser.full_name || detailUser.email : "User activity"}
        description={detailUser?.email}
        width="max-w-2xl"
        footer={
          <div className="flex items-center justify-between gap-3">
            <p className="text-xs text-muted">App activity is reported by the Android client and retained by backend policy.</p>
            <button type="button" className="btn-ghost" onClick={closeDetail}>
              Close
            </button>
          </div>
        }
      >
        {detailUser && (
          <div className="space-y-5">
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-line bg-subtle/60 p-3">
              <div className="flex min-w-0 items-center gap-3">
                <span
                  className={classNames(
                    "grid h-10 w-10 shrink-0 place-items-center rounded-full text-sm font-semibold",
                    detailUser.is_active ? "bg-brand-soft text-brand-strong" : "bg-surface text-muted"
                  )}
                >
                  {(detailUser.full_name || detailUser.email).slice(0, 1).toUpperCase()}
                </span>
                <div className="min-w-0">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <p className="truncate text-sm font-semibold text-ink">{detailUser.full_name || "Unnamed user"}</p>
                    <Badge className={detailUser.role === "admin" ? "border-brand/25 bg-brand-soft text-brand-strong" : ""}>
                      {humanize(detailUser.role)}
                    </Badge>
                    {!detailUser.is_active && <Badge className="border-danger/25 bg-danger-soft text-danger-fg">Blocked</Badge>}
                  </div>
                  <p className="truncate text-xs text-muted">{detailUser.email}</p>
                </div>
              </div>
              <div className="flex rounded-xl border border-line bg-surface p-1">
                {USAGE_PERIODS.map((period) => (
                  <button
                    key={period}
                    type="button"
                    onClick={() => setUsageDays(period)}
                    className={classNames(
                      "rounded-lg px-2.5 py-1 text-xs font-semibold transition",
                      usageDays === period ? "bg-brand-soft text-brand-strong" : "text-muted hover:text-ink"
                    )}
                    aria-pressed={usageDays === period}
                  >
                    {period}d
                  </button>
                ))}
              </div>
            </div>

            <div className="grid grid-cols-2 gap-2 sm:grid-cols-4">
              <div className="panel-soft p-3">
                <p className="g-label">Sessions</p>
                <p className="mt-1 text-xl font-semibold tabular text-ink">{usageBusy && !usage ? "—" : usage?.sessions ?? 0}</p>
              </div>
              <div className="panel-soft p-3">
                <p className="g-label">Screen views</p>
                <p className="mt-1 text-xl font-semibold tabular text-ink">{usageBusy && !usage ? "—" : usageTotals?.screenViews ?? 0}</p>
              </div>
              <div className="panel-soft p-3">
                <p className="g-label">Events</p>
                <p className="mt-1 text-xl font-semibold tabular text-ink">{usageBusy && !usage ? "—" : usageTotals?.totalEvents ?? 0}</p>
              </div>
              <div className="panel-soft p-3">
                <p className="g-label">Devices</p>
                <p className="mt-1 text-xl font-semibold tabular text-ink">{usageBusy && !usage ? "—" : usageTotals?.devices ?? 0}</p>
              </div>
            </div>

            {usageError && (
              <div className="flex flex-wrap items-center justify-between gap-3 rounded-xl border border-danger/25 bg-danger-soft px-3 py-2.5 text-sm text-danger-fg">
                <span>{usageError}</span>
                <button type="button" className="btn-ghost h-8 border border-danger/20 px-2 text-xs" onClick={() => setUsageNonce((current) => current + 1)}>
                  Retry
                </button>
              </div>
            )}

            {usageBusy && !usage && (
              <div className="flex items-center gap-2 rounded-xl border border-line bg-subtle px-4 py-8 text-sm text-muted">
                <Spinner /> Loading activity…
              </div>
            )}

            {usage && (
              <>
                <section>
                  <div className="mb-2 flex items-center justify-between gap-2">
                    <h3 className="flex items-center gap-2 text-sm font-semibold text-ink">
                      <Clock3 className="h-4 w-4 text-brand" />
                      Top screens
                    </h3>
                    <span className="text-xs text-muted">Last {usage.window_days} days</span>
                  </div>
                  {usage.top_screens.length === 0 ? (
                    <p className="rounded-xl border border-dashed border-line bg-subtle/50 px-4 py-5 text-center text-xs text-muted">
                      No screen views recorded in this period.
                    </p>
                  ) : (
                    <div className="space-y-2">
                      {usage.top_screens.map((screen) => (
                        <div key={screen.screen}>
                          <div className="flex justify-between gap-2 text-xs text-ink">
                            <span className="truncate">{humanize(screen.screen)}</span>
                            <span className="tabular text-muted">{screen.count}</span>
                          </div>
                          <Progress value={(screen.count / topScreenMax) * 100} />
                        </div>
                      ))}
                    </div>
                  )}
                </section>

                <section>
                  <h3 className="mb-2 flex items-center gap-2 text-sm font-semibold text-ink">
                    <MonitorSmartphone className="h-4 w-4 text-brand" />
                    Devices
                  </h3>
                  {usage.devices.length === 0 ? (
                    <p className="rounded-xl border border-dashed border-line bg-subtle/50 px-4 py-5 text-center text-xs text-muted">
                      No Guard devices are linked to this account.
                    </p>
                  ) : (
                    <div className="space-y-2">
                      {usage.devices.map((device) => (
                        <div key={device.id} className="rounded-xl border border-line bg-surface p-3">
                          <div className="flex flex-wrap items-center justify-between gap-2">
                            <div className="min-w-0">
                              <p className="truncate text-sm font-medium text-ink">{device.label || "Guard device"}</p>
                              <p className="truncate font-mono text-xs text-muted">{device.id}</p>
                            </div>
                            <div className="flex flex-wrap gap-1.5">
                              <Badge className={device.armed ? "border-success/25 bg-success-soft text-success-fg" : ""}>
                                {device.armed ? "Armed" : "Disarmed"}
                              </Badge>
                              <Badge className={device.push_ready ? "border-info/25 bg-info-soft text-info-fg" : ""}>
                                {device.push_ready ? "Push ready" : "No push token"}
                              </Badge>
                            </div>
                          </div>
                          <div className="mt-1.5 flex flex-wrap justify-between gap-2 text-xs text-muted">
                            <span>App {device.app_version || "unknown"}</span>
                            <span>Last seen {relativeTime(device.last_seen_at)}</span>
                          </div>
                        </div>
                      ))}
                    </div>
                  )}
                </section>

                <section>
                  <h3 className="mb-2 flex items-center gap-2 text-sm font-semibold text-ink">
                    <Activity className="h-4 w-4 text-brand" />
                    Recent events
                  </h3>
                  {usage.recent_events.length === 0 ? (
                    <p className="rounded-xl border border-dashed border-line bg-subtle/50 px-4 py-5 text-center text-xs text-muted">
                      No activity recorded in this period.
                    </p>
                  ) : (
                    <div className="divide-y divide-line rounded-xl border border-line bg-surface">
                      {usage.recent_events.map((event) => (
                        <div key={event.id} className="flex flex-wrap items-start justify-between gap-2 px-3 py-2.5">
                          <div className="min-w-0">
                            <p className="text-sm font-medium text-ink">{humanize(event.event_type)}</p>
                            <p className="mt-0.5 text-xs text-muted">
                              {humanize(event.screen || "app")}
                              {event.duration_seconds ? ` · ${formatDuration(event.duration_seconds)}` : ""}
                            </p>
                          </div>
                          <span className="text-xs text-muted">{relativeTime(event.occurred_at)}</span>
                        </div>
                      ))}
                    </div>
                  )}
                </section>
              </>
            )}
          </div>
        )}
      </Drawer>
    </div>
  );
}
