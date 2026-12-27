"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import {
  Activity,
  ArrowUpRight,
  Bell,
  ChevronRight,
  Download,
  KeyRound,
  MessageSquare,
  PackageCheck,
  Send,
  Settings2,
  Users,
} from "lucide-react";
import { apiFetch } from "@/lib/api";
import type {
  AdminGuardDevice,
  AdminNotificationRow,
  AdminUser,
  AppConfigValues,
  AppRelease,
  NotificationSendResult,
  NotificationUnsendResult,
  UsageOverview,
} from "@/lib/api";
import { classNames, formatDateTime, humanize, relativeTime, severityTone } from "@/lib/admin-ui";
import { Badge, ConfirmDialog, EmptyState, PageHeader, Progress, Spinner } from "@/components/admin/ui";

type Section = "overview" | "message" | "release" | "settings";

type Toast = (tone: "success" | "danger" | "warning" | "info", title: string, message?: string) => void;

type NotificationGroup = {
  key: string;
  title: string;
  body: string;
  createdAt?: string | null;
  recipients: number;
  revokedAt?: string | null;
  targetDeviceId?: string | null;
  ids: string[];
};

export default function AppControlWorkspace({
  token,
  releases,
  config,
  usage,
  notifications,
  users,
  devices,
  onRefresh,
  onToast,
}: {
  token: string;
  releases: AppRelease[];
  config: AppConfigValues | null;
  usage: UsageOverview | null;
  notifications: AdminNotificationRow[];
  users: AdminUser[];
  devices: AdminGuardDevice[];
  onRefresh: () => Promise<void>;
  onToast: Toast;
}) {
  const [section, setSection] = useState<Section>("overview");
  const [usageDays, setUsageDays] = useState(String(usage?.window_days || 7));
  const [usageData, setUsageData] = useState<UsageOverview | null>(usage);
  const [busy, setBusy] = useState("");
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");
  const [advanced, setAdvanced] = useState(false);
  const [configDirty, setConfigDirty] = useState(false);
  const [unsendTarget, setUnsendTarget] = useState<NotificationGroup | null>(null);
  const busyRef = useRef(false);
  const usageTouchedRef = useRef(false);

  const [releaseForm, setReleaseForm] = useState({
    version_code: "",
    version_name: "",
    min_supported_version_code: "",
    apk_url: "",
    sha256: "",
    size_bytes: "",
    release_notes: "",
    force_update: false,
    notify_devices: true,
  });
  const [configForm, setConfigForm] = useState({
    command_poll_minutes: "15",
    force_update_message: "",
    maintenance_banner: "",
    admin_messages_enabled: true,
    photo_capture_default: true,
  });
  const [notifyForm, setNotifyForm] = useState<{
    target_type: "all" | "user" | "device";
    target_id: string;
    title: string;
    body: string;
  }>({ target_type: "all", target_id: "", title: "", body: "" });
  const [sendResult, setSendResult] = useState<NotificationSendResult | null>(null);

  useEffect(() => {
    if (!usage) return;
    if (!usageTouchedRef.current) {
      if (usage.window_days) setUsageDays(String(usage.window_days));
      setUsageData(usage);
      return;
    }
    if (String(usage.window_days) === usageDays) setUsageData(usage);
  }, [usage, usageDays]);

  useEffect(() => {
    if (!config || configDirty) return;
    setConfigForm({
      command_poll_minutes: String(config.command_poll_minutes),
      force_update_message: config.force_update_message || "",
      maintenance_banner: config.maintenance_banner || "",
      admin_messages_enabled: config.admin_messages_enabled,
      photo_capture_default: config.photo_capture_default,
    });
  }, [config, configDirty]);

  const activeRelease = releases.find((release) => release.is_active) ?? null;
  const groups = useMemo<NotificationGroup[]>(() => {
    const map = new Map<string, NotificationGroup>();
    for (const row of notifications) {
      const key = row.batch_id || row.id;
      const existing = map.get(key);
      if (existing) {
        existing.recipients += 1;
        existing.ids.push(row.id);
        if (row.revoked_at) existing.revokedAt = row.revoked_at;
      } else {
        map.set(key, {
          key,
          title: row.title,
          body: row.body,
          createdAt: row.sent_at || row.created_at,
          recipients: 1,
          revokedAt: row.revoked_at,
          targetDeviceId: row.target_device_id,
          ids: [row.id],
        });
      }
    }
    return [...map.values()].sort(
      (a, b) => new Date(b.createdAt || 0).getTime() - new Date(a.createdAt || 0).getTime()
    );
  }, [notifications]);

  const daily = usageData?.daily ?? [];
  const dailyMax = Math.max(1, ...daily.map((entry) => Math.max(entry.active_users, entry.sessions)));

  const run = async (key: string, action: () => Promise<void>) => {
    if (busyRef.current) return;
    busyRef.current = true;
    setBusy(key);
    setError("");
    setNotice("");
    try {
      await action();
    } catch (err) {
      const message = err instanceof Error ? err.message : "Action failed";
      setError(message);
      onToast("danger", "Action failed", message);
    } finally {
      busyRef.current = false;
      setBusy("");
    }
  };

  const loadUsage = async (days: string) => {
    usageTouchedRef.current = true;
    setUsageDays(days);
    await run("usage", async () => {
      const response = await apiFetch<UsageOverview>(`/admin/usage/overview?days=${encodeURIComponent(days)}`, {}, token);
      setUsageData(response);
    });
  };

  const editConfig = (update: (current: typeof configForm) => typeof configForm) => {
    setConfigDirty(true);
    setConfigForm(update);
  };

  const publishRelease = async (event: React.FormEvent) => {
    event.preventDefault();
    const versionCode = Number(releaseForm.version_code);
    const minSupported = releaseForm.force_update
      ? versionCode
      : Number(releaseForm.min_supported_version_code || 1);
    const sizeBytes = releaseForm.size_bytes ? Number(releaseForm.size_bytes) : null;
    if (!Number.isInteger(versionCode) || versionCode < 1) {
      setError("Version code must be a positive integer.");
      return;
    }
    if (!Number.isInteger(minSupported) || minSupported < 1 || minSupported > versionCode) {
      setError("Minimum supported version must be between 1 and the version code.");
      return;
    }
    if (!releaseForm.version_name.trim() || !releaseForm.apk_url.trim()) {
      setError("Version name and APK URL are required.");
      return;
    }
    await run("release:publish", async () => {
      const published = await apiFetch<AppRelease>(
        "/admin/app/releases",
        {
          method: "POST",
          body: JSON.stringify({
            platform: "android",
            version_code: versionCode,
            version_name: releaseForm.version_name.trim(),
            min_supported_version_code: minSupported,
            apk_url: releaseForm.apk_url.trim(),
            sha256: releaseForm.sha256.trim() || null,
            size_bytes: sizeBytes,
            release_notes: releaseForm.release_notes.trim(),
            is_active: true,
            notify_devices: releaseForm.notify_devices,
          }),
        },
        token
      );
      let detail: string;
      if (published.push) {
        detail = `Release published. Force update is active for devices below ${versionCode}. Update push sent to ${published.push.sent}/${published.push.devices} device(s), failed ${published.push.failed}.`;
      } else if (published.push_pending) {
        detail = `Release published. Force update is active for devices below ${versionCode}. Update push is queued until FCM is configured.`;
      } else if (releaseForm.force_update && !releaseForm.notify_devices) {
        detail = `Release published. Force update is active for devices below ${versionCode}. Device push notification was skipped.`;
      } else if (releaseForm.force_update) {
        detail = `Release published. Force update is active for devices below ${versionCode}.`;
      } else {
        detail = "Release published. Devices receive it through update checks.";
      }
      setNotice(detail);
      setReleaseForm((current) => ({
        ...current,
        version_code: "",
        version_name: "",
        min_supported_version_code: "",
        apk_url: "",
        sha256: "",
        size_bytes: "",
        release_notes: "",
        force_update: false,
        notify_devices: true,
      }));
      onToast("success", "Release published");
      await onRefresh();
    });
  };

  const updateRelease = async (release: AppRelease, payload: Record<string, unknown>, message: string) => {
    await run(`release:${release.id}`, async () => {
      const updated = await apiFetch<AppRelease>(`/admin/app/releases/${release.id}`, { method: "PATCH", body: JSON.stringify(payload) }, token);
      let detail = message;
      if (updated.push) {
        detail = `${message} Update push sent to ${updated.push.sent}/${updated.push.devices} device(s), failed ${updated.push.failed}.`;
      } else if (updated.push_pending) {
        detail = `${message} Update push is queued until FCM is configured.`;
      }
      setNotice(detail);
      onToast("success", "Release updated", detail);
      await onRefresh();
    });
  };

  const saveConfig = async (event: React.FormEvent) => {
    event.preventDefault();
    const pollMinutes = Number(configForm.command_poll_minutes);
    if (!Number.isFinite(pollMinutes) || pollMinutes < 5 || pollMinutes > 60) {
      setError("Command poll interval must be between 5 and 60 minutes.");
      return;
    }
    await run("config", async () => {
      await apiFetch<{ values: AppConfigValues }>(
        "/admin/app/config",
        {
          method: "PATCH",
          body: JSON.stringify({
            values: {
              admin_messages_enabled: configForm.admin_messages_enabled,
              photo_capture_default: configForm.photo_capture_default,
              command_poll_minutes: Math.round(pollMinutes),
              maintenance_banner: configForm.maintenance_banner.trim(),
              force_update_message: configForm.force_update_message.trim(),
            },
          }),
        },
        token
      );
      setNotice("Remote app config updated. Devices pick it up on their next sync.");
      setConfigDirty(false);
      onToast("success", "App config saved");
      await onRefresh();
    });
  };

  const sendMessage = async (event: React.FormEvent) => {
    event.preventDefault();
    if (!notifyForm.title.trim() || !notifyForm.body.trim()) {
      setError("Notification title and body are required.");
      return;
    }
    if (notifyForm.target_type !== "all" && !notifyForm.target_id) {
      setError("Select a target user or device.");
      return;
    }
    await run("notify", async () => {
      const result = await apiFetch<NotificationSendResult>(
        "/admin/notifications/send",
        {
          method: "POST",
          body: JSON.stringify({
            target_type: notifyForm.target_type,
            target_id: notifyForm.target_type === "all" ? undefined : notifyForm.target_id,
            title: notifyForm.title.trim(),
            body: notifyForm.body.trim(),
            data: {},
            high_priority: true,
          }),
        },
        token
      );
      setSendResult(result);
      setNotifyForm((current) => ({ ...current, title: "", body: "" }));
      setNotice(
        `Queued for ${result.recipients} recipient${result.recipients === 1 ? "" : "s"}. Push sent ${result.push.sent}, failed ${result.push.failed}, skipped ${result.push.skipped}.`
      );
      onToast("success", "Message queued");
      await onRefresh();
    });
  };

  const unsend = async () => {
    if (!unsendTarget) return;
    await run(`unsend:${unsendTarget.key}`, async () => {
      const result = await apiFetch<NotificationUnsendResult>(
        `/admin/notifications/batches/${encodeURIComponent(unsendTarget.key)}/unsend`,
        { method: "POST" },
        token
      );
      setNotice(`Unsent for ${result.revoked} recipients. Push cleared ${result.push.sent}, failed ${result.push.failed}.`);
      onToast("success", "Message unsent");
      setUnsendTarget(null);
      await onRefresh();
    });
  };

  const sectionTabs: Array<[Section, string, React.ReactNode]> = [
    ["overview", "Overview", <Activity key="overview" className="h-4 w-4" />],
    ["message", "Messages", <MessageSquare key="message" className="h-4 w-4" />],
    ["release", "Releases", <PackageCheck key="release" className="h-4 w-4" />],
    ["settings", "Settings", <Settings2 key="settings" className="h-4 w-4" />],
  ];

  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Administration"
        title="App control"
        description="Android releases, force-update policy, admin messages, remote config, and usage."
        actions={
          activeRelease ? (
            <Badge className={severityTone("success")}>
              v{activeRelease.version_name} active
            </Badge>
          ) : (
            <Badge className={severityTone("warning")}>No active release</Badge>
          )
        }
      />

      <div className="inline-flex flex-wrap rounded-xl border border-line bg-surface p-1">
        {sectionTabs.map(([id, label, icon]) => (
          <button
            key={id}
            type="button"
            onClick={() => {
              setSection(id);
              setError("");
              setNotice("");
            }}
            className={classNames(
              "inline-flex items-center gap-1.5 rounded-lg px-3 py-1.5 text-xs font-medium transition",
              section === id ? "bg-brand-soft text-brand-strong" : "text-muted hover:text-ink"
            )}
          >
            {icon}
            {label}
          </button>
        ))}
      </div>

      {error && <p className="rounded-xl border border-danger/25 bg-danger-soft px-4 py-3 text-sm text-danger-fg">{error}</p>}
      {notice && <p className="rounded-xl border border-success/25 bg-success-soft px-4 py-3 text-sm text-success-fg">{notice}</p>}

      {section === "overview" && (
        <div className="space-y-4">
          <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
            <div className="panel p-4">
              <p className="g-label">Active release</p>
              <p className="mt-1 text-xl font-semibold text-ink">{activeRelease ? `v${activeRelease.version_name}` : "None"}</p>
              <p className="mt-0.5 text-xs text-muted">{activeRelease ? `code ${activeRelease.version_code} · min ${activeRelease.min_supported_version_code}` : "Publish a build to enable updates"}</p>
            </div>
            <div className="panel p-4">
              <p className="g-label">Users</p>
              <p className="mt-1 text-xl font-semibold text-ink">{usageData?.total_users ?? users.length}</p>
              <p className="mt-0.5 text-xs text-muted">{usageData?.blocked_users ?? 0} blocked · {usageData?.new_users ?? 0} new</p>
            </div>
            <div className="panel p-4">
              <p className="g-label">Devices</p>
              <p className="mt-1 text-xl font-semibold text-ink">{usageData?.device_total ?? devices.length}</p>
              <p className="mt-0.5 text-xs text-muted">{usageData?.device_online ?? 0} online · {usageData?.push_ready_devices ?? 0} push ready</p>
            </div>
            <div className="panel p-4">
              <p className="g-label">Push</p>
              <p className="mt-1 text-xl font-semibold text-ink">{config?.admin_messages_enabled ? "Enabled" : "Disabled"}</p>
              <p className="mt-0.5 text-xs text-muted">Poll every {config?.command_poll_minutes ?? 15} min</p>
            </div>
          </div>

          <div className="grid gap-4 xl:grid-cols-2">
            <section className="panel p-4">
              <div className="flex items-center justify-between gap-2">
                <div>
                  <p className="text-sm font-semibold text-ink">Usage overview</p>
                  <p className="mt-0.5 text-xs text-muted">{usageData ? `${usageData.sessions} sessions · ${usageData.active_users} active users · ${Math.round(usageData.avg_session_seconds / 60)}m avg` : "Loading"}</p>
                </div>
                <select className="field h-8 w-auto text-xs" value={usageDays} onChange={(event) => loadUsage(event.target.value)} disabled={busy === "usage"}>
                  <option value="7">7 days</option>
                  <option value="14">14 days</option>
                  <option value="30">30 days</option>
                  <option value="90">90 days</option>
                </select>
              </div>
              <div className="mt-4 flex h-32 items-end gap-1">
                {daily.length === 0 ? (
                  <p className="w-full text-center text-xs text-muted">No usage data.</p>
                ) : (
                  daily.map((entry) => (
                    <div key={entry.date} className="group flex min-w-0 flex-1 flex-col items-center gap-1">
                      <div className="flex w-full items-end justify-center gap-0.5">
                        <div
                          className="w-1/2 rounded-t bg-brand/70 transition group-hover:bg-brand"
                          style={{ height: `${Math.max(3, (entry.active_users / dailyMax) * 100)}%` }}
                          title={`${entry.active_users} active users`}
                        />
                        <div
                          className="w-1/2 rounded-t bg-info/50 transition group-hover:bg-info"
                          style={{ height: `${Math.max(3, (entry.sessions / dailyMax) * 100)}%` }}
                          title={`${entry.sessions} sessions`}
                        />
                      </div>
                      <span className="w-full truncate text-center text-xs text-muted">{entry.date.slice(5)}</span>
                    </div>
                  ))
                )}
              </div>
              <div className="mt-3 flex gap-4 text-xs text-muted">
                <span className="flex items-center gap-1.5"><span className="h-2 w-2 rounded-sm bg-brand" /> Active users</span>
                <span className="flex items-center gap-1.5"><span className="h-2 w-2 rounded-sm bg-info" /> Sessions</span>
              </div>
            </section>

            <section className="panel p-4">
              <p className="text-sm font-semibold text-ink">Top features and builds</p>
              <div className="mt-3 grid gap-4 sm:grid-cols-2">
                <div>
                  <p className="g-label mb-1.5">Features</p>
                  {(usageData?.top_features ?? []).slice(0, 6).map((entry) => (
                    <div key={entry.feature} className="mb-1.5">
                      <div className="flex justify-between text-xs text-ink">
                        <span className="truncate">{humanize(entry.feature)}</span>
                        <span className="tabular text-muted">{entry.count}</span>
                      </div>
                      <Progress value={(entry.count / Math.max(1, (usageData?.top_features ?? [])[0]?.count ?? 1)) * 100} />
                    </div>
                  ))}
                  {(usageData?.top_features ?? []).length === 0 && <p className="text-xs text-muted">No feature data.</p>}
                </div>
                <div>
                  <p className="g-label mb-1.5">Versions</p>
                  {(usageData?.versions ?? []).slice(0, 8).map((entry) => (
                    <div key={entry.app_version} className="flex items-center justify-between border-b border-line py-1.5 text-xs last:border-0">
                      <span className="truncate text-ink">{entry.app_version}</span>
                      <Badge>{entry.devices}</Badge>
                    </div>
                  ))}
                  {(usageData?.versions ?? []).length === 0 && <p className="text-xs text-muted">No version data.</p>}
                </div>
              </div>
            </section>
          </div>

          <section className="panel p-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <p className="text-sm font-semibold text-ink">Recent admin messages</p>
                <p className="mt-0.5 text-xs text-muted">Unsend removes the message from recipient inboxes and clears push.</p>
              </div>
              <button type="button" className="btn-ghost" onClick={() => setSection("message")}>
                Send message
                <ChevronRight className="h-4 w-4" />
              </button>
            </div>
            <div className="mt-3 divide-y divide-line">
              {groups.slice(0, 5).map((group) => (
                <div key={group.key} className="flex flex-wrap items-start gap-2 py-2.5">
                  <Bell className="mt-0.5 h-4 w-4 shrink-0 text-muted" />
                  <div className="min-w-0 flex-1">
                    <p className="truncate text-sm font-medium text-ink">{group.title}</p>
                    <p className="truncate text-xs text-muted">{group.body}</p>
                    <p className="mt-0.5 text-xs text-muted">
                      {group.recipients} recipient{group.recipients === 1 ? "" : "s"} · {relativeTime(group.createdAt)}
                      {group.revokedAt ? " · revoked" : ""}
                    </p>
                  </div>
                  {!group.revokedAt && (
                    <button type="button" className="btn-ghost h-8 px-2 text-xs text-danger-fg" onClick={() => setUnsendTarget(group)}>
                      Unsend
                    </button>
                  )}
                </div>
              ))}
              {groups.length === 0 && <EmptyState title="No admin messages" description="Sent messages appear here." />}
            </div>
          </section>
        </div>
      )}

      {section === "message" && (
        <div className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_minmax(22rem,0.8fr)]">
          <form onSubmit={sendMessage} className="panel space-y-4 p-4">
            <div>
              <h2 className="text-sm font-semibold text-ink">Send admin message</h2>
              <p className="mt-0.5 text-xs text-muted">High-priority notification to all users, one user, or one device.</p>
            </div>
            <div>
              <label className="text-sm font-medium text-ink">Audience</label>
              <div className="mt-1.5 flex flex-wrap gap-1.5">
                {(["all", "user", "device"] as const).map((target) => (
                  <button
                    key={target}
                    type="button"
                    onClick={() => setNotifyForm((current) => ({ ...current, target_type: target, target_id: "" }))}
                    className={classNames(
                      "rounded-lg border px-3 py-1.5 text-xs font-medium capitalize transition",
                      notifyForm.target_type === target
                        ? "border-brand/35 bg-brand-soft text-brand-strong"
                        : "border-line bg-surface text-muted hover:text-ink"
                    )}
                  >
                    {target === "all" ? "Everyone" : target === "user" ? "One user" : "One device"}
                  </button>
                ))}
              </div>
            </div>
            {notifyForm.target_type === "user" && (
              <label className="block text-sm font-medium text-ink">
                User
                <select className="field mt-1.5" value={notifyForm.target_id} onChange={(event) => setNotifyForm((current) => ({ ...current, target_id: event.target.value }))}>
                  <option value="">Select user</option>
                  {users.map((user) => (
                    <option key={user.id} value={user.id}>
                      {user.full_name || user.email} ({user.email})
                    </option>
                  ))}
                </select>
              </label>
            )}
            {notifyForm.target_type === "device" && (
              <label className="block text-sm font-medium text-ink">
                Device
                <select className="field mt-1.5" value={notifyForm.target_id} onChange={(event) => setNotifyForm((current) => ({ ...current, target_id: event.target.value }))}>
                  <option value="">Select device</option>
                  {devices.map((device) => (
                    <option key={device.id} value={device.id}>
                      {device.label || device.model || device.device_fingerprint.slice(0, 8)} — {device.user_email || device.user_name || device.user_id}
                    </option>
                  ))}
                </select>
              </label>
            )}
            <label className="block text-sm font-medium text-ink">
              Title
              <input className="field mt-1.5" value={notifyForm.title} onChange={(event) => setNotifyForm((current) => ({ ...current, title: event.target.value }))} maxLength={120} />
            </label>
            <label className="block text-sm font-medium text-ink">
              Message
              <textarea className="field mt-1.5" rows={5} value={notifyForm.body} onChange={(event) => setNotifyForm((current) => ({ ...current, body: event.target.value }))} maxLength={2000} />
            </label>
            <button type="submit" className="btn-primary" disabled={Boolean(busy)}>
              {busy === "notify" ? <Spinner /> : <Send className="h-4 w-4" />}
              {busy === "notify" ? "Queuing…" : "Send notification"}
            </button>
            {sendResult && (
              <p className="rounded-lg border border-success/25 bg-success-soft px-3 py-2 text-xs text-success-fg">
                Queued {sendResult.recipients}. Push sent {sendResult.push.sent}, failed {sendResult.push.failed}, skipped {sendResult.push.skipped}.{" "}
                {sendResult.fcm_configured ? "FCM configured." : "FCM not configured; devices receive it on inbox sync."}
              </p>
            )}
          </form>

          <section className="panel p-4">
            <p className="text-sm font-semibold text-ink">Recently sent</p>
            <div className="mt-2 divide-y divide-line">
              {groups.slice(0, 15).map((group) => (
                <div key={group.key} className="py-2.5">
                  <div className="flex items-start justify-between gap-2">
                    <div className="min-w-0">
                      <p className="truncate text-xs font-medium text-ink">{group.title}</p>
                      <p className="truncate text-xs text-muted">{group.body}</p>
                      <p className="mt-0.5 text-xs text-muted">{group.recipients} recipients · {relativeTime(group.createdAt)}</p>
                    </div>
                    {group.revokedAt ? (
                      <Badge>Revoked</Badge>
                    ) : (
                      <button type="button" className="btn-ghost h-7 px-2 text-xs text-danger-fg" onClick={() => setUnsendTarget(group)}>
                        Unsend
                      </button>
                    )}
                  </div>
                </div>
              ))}
              {groups.length === 0 && <p className="py-6 text-center text-xs text-muted">No messages sent yet.</p>}
            </div>
          </section>
        </div>
      )}

      {section === "release" && (
        <div className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_minmax(22rem,0.9fr)]">
          <form onSubmit={publishRelease} className="panel space-y-3 p-4">
            <div>
              <h2 className="text-sm font-semibold text-ink">Publish Android release</h2>
              <p className="mt-0.5 text-xs text-muted">Publishing makes the release active. Verify the APK URL and SHA-256 before saving. Devices already on this version code or newer are not blocked by force update.</p>
            </div>
            <div className="grid gap-3 sm:grid-cols-2">
              <label className="text-sm font-medium text-ink">
                Version name
                <input className="field mt-1" placeholder="1.4.0" value={releaseForm.version_name} onChange={(event) => setReleaseForm((current) => ({ ...current, version_name: event.target.value }))} />
              </label>
              <label className="text-sm font-medium text-ink">
                Version code
                <input className="field mt-1 font-mono" inputMode="numeric" placeholder="7" value={releaseForm.version_code} onChange={(event) => setReleaseForm((current) => ({ ...current, version_code: event.target.value }))} />
              </label>
            </div>
            <label className="text-sm font-medium text-ink">
              APK URL
              <input className="field mt-1" placeholder="https://…/GuardianAI.apk" value={releaseForm.apk_url} onChange={(event) => setReleaseForm((current) => ({ ...current, apk_url: event.target.value }))} />
            </label>
            <label className="flex items-center gap-2 rounded-xl border border-warning/25 bg-warning-soft/60 px-3 py-2 text-sm text-warning-fg">
              <input type="checkbox" checked={releaseForm.force_update} onChange={(event) => setReleaseForm((current) => ({ ...current, force_update: event.target.checked }))} />
              Force update: block older devices (version code below {releaseForm.version_code || "this build"}) until they install this build
            </label>
            {releaseForm.force_update && (
              <label className="flex items-center gap-2 rounded-xl border border-line bg-surface px-3 py-2 text-sm text-ink">
                <input type="checkbox" checked={releaseForm.notify_devices} onChange={(event) => setReleaseForm((current) => ({ ...current, notify_devices: event.target.checked }))} />
                Send push notification to every device announcing this required update
              </label>
            )}
            {!releaseForm.force_update && (
              <label className="text-sm font-medium text-ink">
                Minimum supported version code
                <input className="field mt-1 font-mono" placeholder="1" value={releaseForm.min_supported_version_code} onChange={(event) => setReleaseForm((current) => ({ ...current, min_supported_version_code: event.target.value }))} />
              </label>
            )}
            <label className="text-sm font-medium text-ink">
              Release notes
              <textarea className="field mt-1" rows={3} value={releaseForm.release_notes} onChange={(event) => setReleaseForm((current) => ({ ...current, release_notes: event.target.value }))} />
            </label>
            <button type="button" className="btn-ghost px-0 text-xs" onClick={() => setAdvanced((current) => !current)}>
              {advanced ? "Hide" : "Show"} advanced fields (SHA-256 and file size)
            </button>
            {advanced && (
              <div className="grid gap-3 sm:grid-cols-2">
                <label className="text-sm font-medium text-ink">
                  SHA-256
                  <input className="field mt-1 font-mono text-xs" value={releaseForm.sha256} onChange={(event) => setReleaseForm((current) => ({ ...current, sha256: event.target.value }))} />
                </label>
                <label className="text-sm font-medium text-ink">
                  Size (bytes)
                  <input className="field mt-1 font-mono" value={releaseForm.size_bytes} onChange={(event) => setReleaseForm((current) => ({ ...current, size_bytes: event.target.value }))} />
                </label>
              </div>
            )}
            <button type="submit" className="btn-primary" disabled={Boolean(busy)}>
              {busy === "release:publish" ? <Spinner /> : <Download className="h-4 w-4" />}
              {busy === "release:publish" ? "Publishing…" : "Publish release"}
            </button>
          </form>

          <section className="panel p-4">
            <p className="text-sm font-semibold text-ink">Release history</p>
            <p className="mt-0.5 text-xs text-muted">Only the active release is checked by devices. Force update blocks devices below the release version code.</p>
            <div className="mt-2 space-y-2">
              {releases.map((release) => (
                <div key={release.id} className="rounded-xl border border-line bg-surface p-3">
                  <div className="flex flex-wrap items-center justify-between gap-2">
                    <div>
                      <p className="text-sm font-semibold text-ink">v{release.version_name} <span className="font-mono text-xs text-muted">code {release.version_code}</span></p>
                      <p className="mt-0.5 text-xs text-muted">min {release.min_supported_version_code} · {release.platform} · {formatDateTime(release.published_at || release.created_at)}</p>
                      <p className="mt-0.5 text-xs text-muted">
                        Update push: {release.push_announced_at ? `sent ${formatDateTime(release.push_announced_at)}` : release.push_pending ? "queued until FCM is configured" : "not sent"}
                      </p>
                    </div>
                    <Badge className={release.is_active ? severityTone("success") : ""}>{release.is_active ? "Active" : "Inactive"}</Badge>
                  </div>
                  {release.release_notes && <p className="mt-1.5 line-clamp-2 text-xs leading-5 text-muted">{release.release_notes}</p>}
                  <div className="mt-2 flex flex-wrap gap-1.5">
                    <button
                      type="button"
                      className="btn-ghost h-7 px-2 text-xs"
                      onClick={() => updateRelease(release, { is_active: !release.is_active }, `${release.is_active ? "Deactivated" : "Activated"} v${release.version_name}.`)}
                      disabled={Boolean(busy)}
                    >
                      {release.is_active ? "Deactivate" : "Activate"}
                    </button>
                    <button
                      type="button"
                      className="btn-ghost h-7 px-2 text-xs"
                      onClick={() => {
                        const forceActive = release.min_supported_version_code > 1;
                        updateRelease(
                          release,
                          { min_supported_version_code: forceActive ? 1 : release.version_code },
                          forceActive
                            ? `Force update stopped for v${release.version_name}. Older devices can continue on their installed build.`
                            : `Force update enabled for v${release.version_name}. Devices with version code below ${release.version_code} are blocked.`
                        );
                      }}
                      disabled={Boolean(busy) || !release.is_active}
                      title={!release.is_active ? "Activate this release before changing its force-update policy." : undefined}
                    >
                      {release.min_supported_version_code > 1 ? "Stop force" : "Enable force"}
                    </button>
                    <a href={release.apk_url} target="_blank" rel="noreferrer" className="btn-ghost h-7 px-2 text-xs">
                      <ArrowUpRight className="h-3.5 w-3.5" />
                      APK
                    </a>
                  </div>
                </div>
              ))}
              {releases.length === 0 && <EmptyState icon={<PackageCheck className="h-5 w-5" />} title="No releases" description="Publish the first Android build." />}
            </div>
          </section>
        </div>
      )}

      {section === "settings" && (
        <form onSubmit={saveConfig} className="grid gap-4 xl:grid-cols-2">
          <section className="panel space-y-4 p-4">
            <div className="flex flex-wrap items-center justify-between gap-2">
              <div>
                <h2 className="text-sm font-semibold text-ink">Remote app configuration</h2>
                <p className="mt-0.5 text-xs text-muted">Devices pick these up on their next sync.</p>
              </div>
              {configDirty && <Badge className={severityTone("warning")}>Unsaved changes</Badge>}
            </div>
            <label className="block text-sm font-medium text-ink">
              Command poll interval (minutes)
              <input className="field mt-1 font-mono" type="number" min={5} max={60} value={configForm.command_poll_minutes} onChange={(event) => editConfig((current) => ({ ...current, command_poll_minutes: event.target.value }))} />
              <span className="mt-1 block text-xs font-normal text-muted">5–60 minutes. Also shown in command delivery notices.</span>
            </label>
            <label className="block text-sm font-medium text-ink">
              Maintenance banner
              <textarea className="field mt-1" rows={2} value={configForm.maintenance_banner} onChange={(event) => editConfig((current) => ({ ...current, maintenance_banner: event.target.value }))} placeholder="Leave empty to hide the banner." />
            </label>
            <label className="block text-sm font-medium text-ink">
              Force update message
              <textarea className="field mt-1" rows={2} value={configForm.force_update_message} onChange={(event) => editConfig((current) => ({ ...current, force_update_message: event.target.value }))} />
            </label>
            <button type="submit" className="btn-primary" disabled={Boolean(busy)}>
              {busy === "config" ? <Spinner /> : <Settings2 className="h-4 w-4" />}
              {busy === "config" ? "Saving…" : "Save configuration"}
            </button>
          </section>

          <section className="panel space-y-3 p-4">
            <div>
              <h2 className="text-sm font-semibold text-ink">Feature switches</h2>
              <p className="mt-0.5 text-xs text-muted">Admin messages and default photo capture behavior.</p>
            </div>
            {[
              ["admin_messages_enabled", "Admin messages enabled", "Allow the message composer to deliver push and inbox notifications."],
              ["photo_capture_default", "Photo capture default", "Preselect photo capture during incident intake where supported."],
            ].map(([key, label, hint]) => (
              <label key={key} className="flex items-start justify-between gap-3 rounded-xl border border-line bg-subtle px-3 py-3">
                <span>
                  <span className="block text-sm font-medium text-ink">{label}</span>
                  <span className="mt-0.5 block text-xs leading-5 text-muted">{hint}</span>
                </span>
                <input
                  type="checkbox"
                  className="mt-1 h-4 w-4"
                  checked={Boolean(configForm[key as "admin_messages_enabled" | "photo_capture_default"])}
                  onChange={(event) =>
                    editConfig((current) => ({ ...current, [key]: event.target.checked }))
                  }
                />
              </label>
            ))}
            <div className="rounded-xl border border-line bg-surface p-3">
              <p className="flex items-center gap-2 text-xs font-semibold text-ink">
                <KeyRound className="h-4 w-4" />
                Provider readiness
              </p>
              <p className="mt-1 text-xs leading-5 text-muted">
                Push delivery depends on backend FCM credentials. When missing, messages stay in the device inbox until
                the next sync. Check the delivery result after sending.
              </p>
            </div>
          </section>
        </form>
      )}

      <ConfirmDialog
        open={Boolean(unsendTarget)}
        onClose={() => {
          if (!busy) setUnsendTarget(null);
        }}
        title="Unsend this message?"
        description={`Remove "${unsendTarget?.title || "message"}" from every recipient inbox and ask devices to clear the notification. This cannot be undone.`}
        confirmLabel="Unsend message"
        tone="danger"
        busy={Boolean(busy)}
        onConfirm={() => void unsend()}
      />
    </div>
  );
}
