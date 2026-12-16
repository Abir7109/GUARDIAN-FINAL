"use client";

import React, { useEffect, useMemo, useState } from "react";
import {
  Activity,
  AlertTriangle,
  Bot,
  CheckCircle2,
  FileText,
  PhoneCall,
  Send,
  Shield,
  Sparkles,
  Zap,
} from "lucide-react";
import { apiFetch } from "@/lib/api";
import type {
  AutopilotActivity,
  AutopilotConfig,
  AutopilotSettingsPayload,
  AutopilotStatus,
} from "@/lib/api";
import { classNames, compactNumber, formatDuration, humanize, relativeTime, severityTone } from "@/lib/admin-ui";
import { Badge, EmptyState, PageHeader, Progress, Spinner } from "@/components/admin/ui";

type Form = {
  autonomy: "observe" | "draft";
  auto_gd_draft: boolean;
  auto_checkin: boolean;
  auto_emergency_contact: boolean;
  notify_admins: boolean;
  daily_token_budget: number;
  daily_call_budget: number;
  min_llm_interval_seconds: number;
  max_actions_per_hour: number;
  device_cooldown_minutes: number;
  offline_threshold_minutes: number;
  provider: "gemini" | "groq";
  model: string;
  fallback_model: string;
};

function formFrom(config: AutopilotConfig): Form {
  return {
    autonomy: config.autonomy,
    auto_gd_draft: config.auto_gd_draft,
    auto_checkin: config.auto_checkin,
    auto_emergency_contact: config.auto_emergency_contact,
    notify_admins: config.notify_admins,
    daily_token_budget: config.daily_token_budget,
    daily_call_budget: config.daily_call_budget,
    min_llm_interval_seconds: config.min_llm_interval_seconds,
    max_actions_per_hour: config.max_actions_per_hour,
    device_cooldown_minutes: config.device_cooldown_minutes,
    offline_threshold_minutes: config.offline_threshold_minutes,
    provider: config.provider,
    model: config.model,
    fallback_model: config.fallback_model,
  };
}

function activityIcon(kind: string) {
  if (kind === "gd_draft") return <FileText className="h-4 w-4" />;
  if (kind === "checkin") return <Send className="h-4 w-4" />;
  if (kind === "emergency_contact") return <PhoneCall className="h-4 w-4" />;
  if (kind === "triage") return <Sparkles className="h-4 w-4" />;
  return <Activity className="h-4 w-4" />;
}

export default function AutomationWorkspace({
  token,
  status,
  isAdmin,
  onStatusChange,
  onRefresh,
  onToast,
}: {
  token: string;
  status: AutopilotStatus | null;
  isAdmin: boolean;
  onStatusChange: (status: AutopilotStatus) => void;
  onRefresh: () => Promise<void>;
  onToast: (tone: "success" | "danger" | "warning" | "info", title: string, message?: string) => void;
}) {
  const [form, setForm] = useState<Form | null>(status ? formFrom(status.config) : null);
  const [activity, setActivity] = useState<AutopilotActivity[]>(status?.activity ?? []);
  const [busy, setBusy] = useState(false);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  useEffect(() => {
    if (status) {
      setForm(formFrom(status.config));
      setActivity(status.activity ?? []);
    }
  }, [status?.config.updated_at, status?.armed]);

  const armed = status?.armed ?? false;

  useEffect(() => {
    if (!isAdmin || !token) return;
    let cancelled = false;
    const load = async () => {
      try {
        const rows = await apiFetch<AutopilotActivity[]>("/admin/autopilot/activity?limit=40", {}, token);
        if (!cancelled) setActivity(rows);
      } catch {
        // Status polling remains the source of truth.
      }
    };
    void load();
    const timer = window.setInterval(load, armed ? 5000 : 20000);
    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [isAdmin, token, armed]);

  const usage = status?.usage;
  const callsPct = usage && usage.calls_cap > 0 ? Math.min(100, Math.round((usage.calls_today / usage.calls_cap) * 100)) : 0;
  const tokensPct = usage && usage.tokens_cap > 0 ? Math.min(100, Math.round((usage.tokens_today / usage.tokens_cap) * 100)) : 0;
  const actionsPct = usage && usage.actions_cap > 0 ? Math.min(100, Math.round((usage.actions_last_hour / usage.actions_cap) * 100)) : 0;
  const feed = useMemo(() => activity.length > 0 ? activity : status?.activity ?? [], [activity, status]);

  const toggle = async () => {
    if (!isAdmin || busy) return;
    setBusy(true);
    setError("");
    setNotice("");
    try {
      const response = await apiFetch<AutopilotStatus>(
        armed ? "/admin/autopilot/disengage" : "/admin/autopilot/engage",
        { method: "POST" },
        token
      );
      onStatusChange(response);
      setNotice(
        response.armed
          ? "Autopilot is on duty. Your current page will not change; tab cycling is disabled."
          : "Control returned to the operator. Review the handover activity."
      );
      onToast("success", response.armed ? "Autopilot engaged" : "Operator control restored");
      await onRefresh();
    } catch (err) {
      const message = err instanceof Error ? err.message : "Autopilot request failed";
      setError(message);
      onToast("danger", "Autopilot request failed", message);
    } finally {
      setBusy(false);
    }
  };

  const save = async () => {
    if (!form || saving) return;
    setSaving(true);
    setError("");
    setNotice("");
    try {
      const payload: AutopilotSettingsPayload = { ...form };
      await apiFetch<AutopilotConfig>(
        "/admin/autopilot/settings",
        { method: "PUT", body: JSON.stringify(payload) },
        token
      );
      setNotice("Autopilot policy saved. New caps apply to the next tick.");
      onToast("success", "Autopilot policy saved");
      await onRefresh();
    } catch (err) {
      const message = err instanceof Error ? err.message : "Could not save autopilot settings";
      setError(message);
      onToast("danger", "Save failed", message);
    } finally {
      setSaving(false);
    }
  };

  if (!isAdmin) {
    return (
      <div className="space-y-4">
        <PageHeader eyebrow="Automate" title="AI autopilot" />
        <section className="panel">
          <EmptyState icon={<Bot className="h-5 w-5" />} title="Administrator only" description="Reviewers cannot arm or configure autopilot." />
        </section>
      </div>
    );
  }

  if (!status || !form) {
    return (
      <div className="space-y-4 animate-fade-in">
        <PageHeader eyebrow="Automate" title="AI autopilot" description="Watch mode, budgets, and activity." />
        <section className="panel">
          <EmptyState icon={<Bot className="h-5 w-5" />} title="Autopilot status loading" description="Refresh if this persists." />
        </section>
      </div>
    );
  }

  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Automate"
        title="AI autopilot"
        description="A manually armed watch mode with capped drafting and notifications. It never approves, closes, deletes, or files a GD."
        actions={
          <>
            <Badge className={armed ? severityTone("success") : ""}>{armed ? `On duty ${formatDuration(status.elapsed_seconds)}` : "Off duty"}</Badge>
            <button type="button" className={armed ? "btn-danger-soft" : "btn-primary"} onClick={toggle} disabled={busy}>
              {busy ? <Spinner /> : <Shield className="h-4 w-4" />}
              {busy ? "Updating…" : armed ? "Resume operator control" : "Hand over to AI"}
            </button>
          </>
        }
      />

      {error && <p className="rounded-xl border border-danger/25 bg-danger-soft px-4 py-3 text-sm text-danger-fg">{error}</p>}
      {notice && <p className="rounded-xl border border-success/25 bg-success-soft px-4 py-3 text-sm text-success-fg">{notice}</p>}
      {!armed && (
        <p className="rounded-xl border border-line bg-subtle px-4 py-3 text-sm text-muted">
          Autopilot is off duty. The current page will not cycle automatically. Engage only when you intend to delegate
          drafting and capped notifications.
        </p>
      )}

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <div className="panel p-4">
          <p className="g-label">Provider</p>
          <p className="mt-1 text-xl font-semibold capitalize text-ink">{status.config.provider}</p>
          <p className="mt-0.5 truncate text-xs text-muted">{status.config.model}</p>
        </div>
        <div className="panel p-4">
          <p className="g-label">Calls today</p>
          <p className="mt-1 text-xl font-semibold tabular text-ink">{usage?.calls_today ?? 0} <span className="text-sm text-muted">/ {usage?.calls_cap ?? 0}</span></p>
          <div className="mt-2"><Progress value={callsPct} tone={callsPct >= 100 ? "danger" : "brand"} /></div>
        </div>
        <div className="panel p-4">
          <p className="g-label">Tokens today</p>
          <p className="mt-1 text-xl font-semibold tabular text-ink">{compactNumber(usage?.tokens_today ?? 0)} <span className="text-sm text-muted">/ {compactNumber(usage?.tokens_cap ?? 0)}</span></p>
          <div className="mt-2"><Progress value={tokensPct} tone={tokensPct >= 100 ? "danger" : "brand"} /></div>
        </div>
        <div className="panel p-4">
          <p className="g-label">Actions last hour</p>
          <p className="mt-1 text-xl font-semibold tabular text-ink">{usage?.actions_last_hour ?? 0} <span className="text-sm text-muted">/ {usage?.actions_cap ?? 0}</span></p>
          <div className="mt-2"><Progress value={actionsPct} tone={actionsPct >= 100 ? "danger" : "warning"} /></div>
        </div>
      </div>

      {usage?.budget_block_reason && (
        <p className="flex items-start gap-2 rounded-xl border border-warning/25 bg-warning-soft px-4 py-3 text-sm text-warning-fg">
          <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
          Budget block: {usage.budget_block_reason}
        </p>
      )}

      <div className="grid gap-4 xl:grid-cols-[minmax(0,1.1fr)_minmax(0,0.9fr)]">
        <section className="panel p-4">
          <div className="flex items-center justify-between gap-2">
            <div>
              <h2 className="flex items-center gap-2 text-sm font-semibold text-ink">
                <Bot className="h-4 w-4 text-brand" />
                Policy and budgets
              </h2>
              <p className="mt-0.5 text-xs text-muted">Caps are enforced per tick and per rolling hour.</p>
            </div>
            <Badge>{humanize(status.config.autonomy)}</Badge>
          </div>

          <div className="mt-3 grid gap-2 sm:grid-cols-2">
            {[
              ["auto_gd_draft", "Auto-draft GD", "Create internal drafts only; never file."],
              ["auto_checkin", "Auto check-in", "Send a check-in to recently affected devices."],
              ["auto_emergency_contact", "Emergency contact", "Trigger contact delivery within provider policy."],
              ["notify_admins", "Notify admins", "Post a dashboard notification for autopilot actions."],
            ].map(([key, label, hint]) => (
              <label key={key} className="flex items-start justify-between gap-2 rounded-lg border border-line bg-subtle px-3 py-2.5">
                <span>
                  <span className="block text-xs font-medium text-ink">{label}</span>
                  <span className="mt-0.5 block text-xs leading-4 text-muted">{hint}</span>
                </span>
                <input
                  type="checkbox"
                  className="mt-1 h-4 w-4"
                  checked={Boolean(form[key as keyof Form])}
                  onChange={(event) => setForm((current) => current ? { ...current, [key]: event.target.checked } : current)}
                />
              </label>
            ))}
          </div>

          <div className="mt-3 grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
            {[
              ["daily_call_budget", "Daily calls", 1, 10000],
              ["daily_token_budget", "Daily tokens", 1000, 10000000],
              ["min_llm_interval_seconds", "Min LLM interval (s)", 5, 3600],
              ["max_actions_per_hour", "Max actions/hour", 1, 500],
              ["device_cooldown_minutes", "Device cooldown (m)", 1, 1440],
              ["offline_threshold_minutes", "Offline threshold (m)", 1, 1440],
            ].map(([key, label, min, max]) => (
              <label key={String(key)} className="block text-xs font-medium text-ink">
                {label}
                <input
                  type="number"
                  min={min as number}
                  max={max as number}
                  className="field mt-1 font-mono text-xs"
                  value={String(form[key as keyof Form])}
                  onChange={(event) => {
                    const next = Number(event.target.value);
                    if (Number.isFinite(next)) {
                      setForm((current) =>
                        current ? { ...current, [key as string]: Math.min(max as number, Math.max(min as number, next)) } : current
                      );
                    }
                  }}
                />
              </label>
            ))}
          </div>

          <div className="mt-3 grid gap-3 sm:grid-cols-3">
            <label className="text-xs font-medium text-ink">
              Autonomy
              <select className="field mt-1" value={form.autonomy} onChange={(event) => setForm((current) => current ? { ...current, autonomy: event.target.value as Form["autonomy"] } : current)}>
                <option value="observe">Observe only</option>
                <option value="draft">Draft and limit actions</option>
              </select>
            </label>
            <label className="text-xs font-medium text-ink">
              Provider
              <select className="field mt-1" value={form.provider} onChange={(event) => setForm((current) => current ? { ...current, provider: event.target.value as Form["provider"] } : current)}>
                <option value="groq">Groq</option>
                <option value="gemini">Gemini</option>
              </select>
            </label>
            <label className="text-xs font-medium text-ink">
              Model
              <input className="field mt-1 font-mono text-xs" value={form.model} onChange={(event) => setForm((current) => current ? { ...current, model: event.target.value } : current)} />
            </label>
          </div>

          <button type="button" className="btn-primary mt-3" onClick={save} disabled={saving}>
            {saving ? <Spinner /> : <Zap className="h-4 w-4" />}
            {saving ? "Saving policy…" : "Save policy"}
          </button>
        </section>

        <section className="panel p-4">
          <div className="flex items-center justify-between gap-2">
            <h2 className="flex items-center gap-2 text-sm font-semibold text-ink">
              <Activity className="h-4 w-4 text-brand" />
              Activity feed
            </h2>
            <button type="button" className="btn-ghost h-7 px-2 text-xs" onClick={() => void onRefresh()}>
              Refresh
            </button>
          </div>
          <div className="mt-2 max-h-[38rem] space-y-2 overflow-y-auto thin-scrollbar">
            {feed.length === 0 ? (
              <EmptyState icon={<Activity className="h-5 w-5" />} title="No autopilot activity" description="Actions and handovers appear here." />
            ) : (
              feed.map((item) => (
                <div key={item.id} className="flex items-start gap-2 rounded-lg border border-line bg-surface px-3 py-2">
                  <span className="mt-0.5 text-muted">{activityIcon(item.kind)}</span>
                  <div className="min-w-0 flex-1">
                    <div className="flex flex-wrap items-center gap-1.5">
                      <p className="text-xs font-medium text-ink">{item.title}</p>
                      <Badge className={severityTone(item.status === "success" ? "success" : item.status === "error" ? "critical" : "warning")}>
                        {humanize(item.status)}
                      </Badge>
                    </div>
                    <p className="mt-0.5 text-xs leading-5 text-muted">{item.detail}</p>
                    <p className="mt-0.5 text-xs text-muted">
                      {relativeTime(item.created_at)}
                      {item.tokens_used > 0 ? ` · ${item.tokens_used} tokens` : ""}
                    </p>
                  </div>
                </div>
              ))
            )}
          </div>
        </section>
      </div>

      <section className="panel p-4">
        <div className="flex flex-wrap items-start gap-3">
          <span className="grid h-9 w-9 place-items-center rounded-xl bg-brand-soft text-brand-strong">
            <CheckCircle2 className="h-4 w-4" />
          </span>
          <div>
            <p className="text-sm font-semibold text-ink">Safety boundary</p>
            <p className="mt-0.5 max-w-4xl text-xs leading-5 text-muted">
              Autopilot can draft GD text, request check-ins, notify operators, and trigger contact actions within caps.
              It cannot approve or reject reviews, close incidents, delete data, change roles, publish releases, or submit
              an official GD. Every action is shown in the activity feed and audit log.
            </p>
          </div>
        </div>
      </section>
    </div>
  );
}
