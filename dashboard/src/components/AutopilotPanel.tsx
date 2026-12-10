"use client";

import { useEffect, useMemo, useState } from "react";
import { Activity, FileText, PhoneCall, Send, Shield, Sparkles } from "lucide-react";
import {
  apiFetch,
  type AutopilotActivity,
  type AutopilotConfig,
  type AutopilotSettingsPayload,
  type AutopilotStatus,
} from "@/lib/api";

type FormState = {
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
  takeover_cycle_seconds: number;
  provider: "gemini" | "groq";
  model: string;
  fallback_model: string;
};

function compact(value?: number | null): string {
  if (value === null || value === undefined) return "—";
  if (value >= 1_000_000) return `${(value / 1_000_000).toFixed(1)}M`;
  if (value >= 1_000) return `${(value / 1_000).toFixed(1)}k`;
  return String(value);
}

function duration(seconds?: number | null): string {
  const total = Math.max(0, Math.round(seconds ?? 0));
  const hours = Math.floor(total / 3600);
  const mins = Math.floor((total % 3600) / 60);
  if (hours > 0) return `${hours}h ${String(mins).padStart(2, "0")}m`;
  return `${mins}m`;
}

function ago(iso?: string | null): string {
  if (!iso) return "—";
  const seconds = Math.max(0, Math.round((Date.now() - new Date(iso).getTime()) / 1000));
  if (seconds < 5) return "just now";
  if (seconds < 60) return `${seconds}s ago`;
  const mins = Math.round(seconds / 60);
  if (mins < 60) return `${mins}m ago`;
  const hours = Math.round(mins / 60);
  return `${hours}h ago`;
}

function formFromConfig(config: AutopilotConfig): FormState {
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
    takeover_cycle_seconds: config.takeover_cycle_seconds,
    provider: config.provider,
    model: config.model,
    fallback_model: config.fallback_model,
  };
}

function activityDot(status: AutopilotActivity["status"]): string {
  if (status === "success") return "bg-[#5F7562]";
  if (status === "warning" || status === "error") return "bg-[#B94444]";
  return "bg-[#1F2421]/30";
}

function activityIcon(kind: string) {
  switch (kind) {
    case "triage":
      return <Sparkles className="h-3.5 w-3.5" strokeWidth={1.75} />;
    case "gd_draft":
      return <FileText className="h-3.5 w-3.5" strokeWidth={1.75} />;
    case "checkin":
      return <Send className="h-3.5 w-3.5" strokeWidth={1.75} />;
    case "emergency_contact":
      return <PhoneCall className="h-3.5 w-3.5" strokeWidth={1.75} />;
    case "notification":
      return <Sparkles className="h-3.5 w-3.5" strokeWidth={1.75} />;
    case "handover":
    case "engaged":
      return <Shield className="h-3.5 w-3.5" strokeWidth={1.75} />;
    default:
      return <Activity className="h-3.5 w-3.5" strokeWidth={1.75} />;
  }
}

function NumberField({
  label,
  value,
  min,
  max,
  onChange,
}: {
  label: string;
  value: number;
  min: number;
  max: number;
  onChange: (value: number) => void;
}) {
  return (
    <label className="block">
      <span className="text-[10px] uppercase tracking-[0.12em] text-[#78817B]">{label}</span>
      <input
        type="number"
        min={min}
        max={max}
        value={value}
        onChange={(event) => {
          const next = Number(event.target.value);
          if (Number.isFinite(next)) onChange(Math.min(max, Math.max(min, next)));
        }}
        className="field mt-1 w-full py-1.5 font-mono text-xs tabular-nums"
      />
    </label>
  );
}

function Toggle({
  label,
  checked,
  onChange,
}: {
  label: string;
  checked: boolean;
  onChange: (value: boolean) => void;
}) {
  return (
    <label className="flex items-center justify-between gap-3 rounded-lg border border-[#1F2421]/10 bg-[#FCFCFA] px-3 py-2">
      <span className="text-[11px] font-medium text-[#2C322E]">{label}</span>
      <input
        type="checkbox"
        checked={checked}
        onChange={(event) => onChange(event.target.checked)}
        className="h-3.5 w-3.5 accent-[#5F7562]"
      />
    </label>
  );
}

export default function AutopilotPanel({
  token,
  isAdmin,
  status,
  busy,
  onToggleArm,
  onRefresh,
}: {
  token: string;
  isAdmin: boolean;
  status: AutopilotStatus | null;
  busy: boolean;
  onToggleArm: () => void;
  onRefresh: () => void;
}) {
  const [form, setForm] = useState<FormState | null>(status ? formFromConfig(status.config) : null);
  const [history, setHistory] = useState<AutopilotActivity[]>(status?.activity ?? []);
  const [saving, setSaving] = useState(false);
  const [error, setError] = useState("");
  const [notice, setNotice] = useState("");

  const armed = status?.armed ?? false;

  useEffect(() => {
    if (status) setForm(formFromConfig(status.config));
    // Reset the editable form only when the persisted config changes, not on every status poll.
  }, [status?.config.updated_at]);

  useEffect(() => {
    if (!isAdmin || !token) return;
    let cancelled = false;
    const load = () => {
      apiFetch<AutopilotActivity[]>("/admin/autopilot/activity?limit=40", {}, token)
        .then((rows) => {
          if (!cancelled) setHistory(rows);
        })
        .catch(() => {
          // The activity feed is best-effort; the status poll still drives the HUD.
        });
    };
    load();
    const timer = window.setInterval(load, armed ? 4000 : 15000);
    return () => {
      cancelled = true;
      window.clearInterval(timer);
    };
  }, [isAdmin, token, armed]);

  const feed = useMemo(
    () => (history.length > 0 ? history : status?.activity ?? []),
    [history, status]
  );

  if (!isAdmin) return null;
  if (!status || !form) {
    return (
      <section className="panel p-5">
        <p className="text-xs text-[#78817B]">Autopilot settings are loading…</p>
      </section>
    );
  }

  const usage = status.usage;
  const callsPct =
    usage.calls_cap > 0 ? Math.min(100, Math.round((usage.calls_today / usage.calls_cap) * 100)) : 0;
  const tokensPct =
    usage.tokens_cap > 0 ? Math.min(100, Math.round((usage.tokens_today / usage.tokens_cap) * 100)) : 0;

  async function save() {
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
      setNotice("Settings saved. New caps apply to the next tick.");
      onRefresh();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not save autopilot settings.");
    } finally {
      setSaving(false);
    }
  }

  return (
    <section className="panel p-5">
      <div className="flex flex-wrap items-center justify-between gap-3">
        <div className="flex items-center gap-2">
          <span
            className={`h-2 w-2 rounded-full ${status.armed ? "bg-[#5F7562]" : "bg-[#1F2421]/25"}`}
          />
          <h2 className="text-sm font-semibold text-[#1F2421]">AI Autopilot</h2>
          <span className="font-mono text-[10px] tabular-nums text-[#78817B]">
            {status.armed ? `on duty · ${duration(status.elapsed_seconds)}` : "off duty"}
          </span>
        </div>
        <button
          onClick={onToggleArm}
          disabled={busy}
          className={`rounded-lg px-3.5 py-1.5 text-xs font-semibold transition disabled:opacity-50 ${
            status.armed
              ? "border border-[#B94444]/35 bg-[#B94444]/[0.06] text-[#9E3B3B] hover:bg-[#B94444]/10"
              : "bg-[#5F7562] text-[#FAFBF9] hover:brightness-110"
          }`}
        >
          {busy ? "Updating…" : status.armed ? "Resume control" : "Hand over to AI"}
        </button>
      </div>

      <p className="mt-1 text-[11px] text-[#78817B]">
        Manual arm only. Draft + limited action: GD drafts, check-ins, notifications. No approvals,
        closures, deletes, or official GD filing.
      </p>

      <div className="mt-4 grid gap-3 sm:grid-cols-3">
        <div className="rounded-lg border border-[#1F2421]/10 bg-[#FCFCFA] p-3">
          <p className="text-[10px] uppercase tracking-[0.12em] text-[#78817B]">Calls today</p>
          <p className="mt-1 font-mono text-sm tabular-nums text-[#2C322E]">
            {usage.calls_today} <span className="text-[#A9AFA9]">/ {usage.calls_cap}</span>
          </p>
          <div className="mt-2 h-1 overflow-hidden rounded-full bg-[#1F2421]/10">
            <div
              className={`h-full rounded-full ${callsPct >= 100 ? "bg-[#B94444]" : "bg-[#5F7562]"}`}
              style={{ width: `${callsPct}%` }}
            />
          </div>
        </div>
        <div className="rounded-lg border border-[#1F2421]/10 bg-[#FCFCFA] p-3">
          <p className="text-[10px] uppercase tracking-[0.12em] text-[#78817B]">Tokens today</p>
          <p className="mt-1 font-mono text-sm tabular-nums text-[#2C322E]">
            {compact(usage.tokens_today)}{" "}
            <span className="text-[#A9AFA9]">/ {compact(usage.tokens_cap)}</span>
          </p>
          <div className="mt-2 h-1 overflow-hidden rounded-full bg-[#1F2421]/10">
            <div
              className={`h-full rounded-full ${tokensPct >= 100 ? "bg-[#B94444]" : "bg-[#5F7562]"}`}
              style={{ width: `${tokensPct}%` }}
            />
          </div>
        </div>
        <div className="rounded-lg border border-[#1F2421]/10 bg-[#FCFCFA] p-3">
          <p className="text-[10px] uppercase tracking-[0.12em] text-[#78817B]">Free quota</p>
          <p className="mt-1 font-mono text-sm tabular-nums text-[#2C322E]">
            {usage.provider_calls_today}{" "}
            <span className="text-[#A9AFA9]">/ {usage.free_requests_per_day ?? "—"} req</span>
          </p>
          <p className="mt-1 font-mono text-[9px] tabular-nums text-[#A9AFA9]">
            {usage.provider} · {status.config.model}
          </p>
        </div>
      </div>

      {usage.budget_block_reason && (
        <p className="mt-3 rounded-lg border border-[#B94444]/25 bg-[#B94444]/[0.06] px-3 py-2 text-[11px] text-[#9E3B3B]">
          Deterministic fallback active: {usage.budget_block_reason}
        </p>
      )}

      <div className="mt-5 grid gap-5 xl:grid-cols-[1.05fr_1fr]">
        <div className="space-y-3">
          <div>
            <div className="flex items-center justify-between gap-2">
              <p className="text-[10px] uppercase tracking-[0.12em] text-[#78817B]">
                Live activity
              </p>
              <span className="inline-flex items-center gap-1 font-mono text-[9px] uppercase tracking-[0.08em] text-[#5F7562]">
                <span className="relative flex h-1.5 w-1.5">
                  <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-[#5F7562]/50" />
                  <span className="relative inline-flex h-1.5 w-1.5 rounded-full bg-[#5F7562]" />
                </span>
                live · {armed ? "4s" : "15s"} refresh
              </span>
            </div>
            {feed.length === 0 ? (
              <p className="mt-2 text-[11px] text-[#78817B]">
                No autopilot activity yet. Arm it before leaving the panel.
              </p>
            ) : (
              <ul className="mt-2 max-h-80 space-y-2 overflow-y-auto pr-1">
                {feed.slice(0, 20).map((entry, index) => (
                  <li
                    key={entry.id}
                    className={`flex items-start gap-2 ${
                      index === 0
                        ? "-mx-2 rounded-lg border border-[#5F7562]/20 bg-[#5F7562]/[0.06] px-2 py-1.5"
                        : ""
                    }`}
                  >
                    <span className={`mt-1 h-1.5 w-1.5 rounded-full ${activityDot(entry.status)}`} />
                    <span className="mt-0.5 text-[#5F6862]">{activityIcon(entry.kind)}</span>
                    <div className="min-w-0">
                      <p className="truncate text-[11px] font-medium text-[#2C322E]">
                        {entry.title}
                      </p>
                      {entry.detail && (
                        <p className="line-clamp-2 text-[10px] text-[#78817B]">{entry.detail}</p>
                      )}
                      <p className="font-mono text-[9px] tabular-nums text-[#A9AFA9]">
                        {ago(entry.created_at)}
                        {entry.tokens_used > 0 ? ` · ${compact(entry.tokens_used)} tok` : ""}
                        {index === 0 ? " · latest" : ""}
                      </p>
                    </div>
                  </li>
                ))}
              </ul>
            )}
          </div>
        </div>

        <div className="space-y-3">
          <div className="grid gap-2 sm:grid-cols-2">
            <label className="block">
              <span className="text-[10px] uppercase tracking-[0.12em] text-[#78817B]">
                Autonomy
              </span>
              <select
                value={form.autonomy}
                onChange={(event) =>
                  setForm({ ...form, autonomy: event.target.value as FormState["autonomy"] })
                }
                className="field mt-1 w-full py-1.5 text-xs"
              >
                <option value="draft">Draft + limited action</option>
                <option value="observe">Observe only</option>
              </select>
            </label>
            <label className="block">
              <span className="text-[10px] uppercase tracking-[0.12em] text-[#78817B]">
                Provider
              </span>
              <select
                value={form.provider}
                onChange={(event) => {
                  const provider = event.target.value as FormState["provider"];
                  const next = {
                    ...form,
                    provider,
                    fallback_model: provider === "gemini" ? "openai/gpt-oss-20b" : "gemini-3.5-flash-lite",
                  };
                  if (provider === "gemini" && !form.model.startsWith("gemini")) {
                    next.model = "gemini-3.5-flash-lite";
                  }
                  if (provider === "groq" && form.model.startsWith("gemini")) {
                    next.model = "openai/gpt-oss-120b";
                  }
                  setForm(next);
                }}
                className="field mt-1 w-full py-1.5 text-xs"
              >
                <option value="gemini">Gemini (free tier)</option>
                <option value="groq">Groq (free tier)</option>
              </select>
            </label>
          </div>

          <div className="grid gap-2 sm:grid-cols-2">
            <label className="block">
              <span className="text-[10px] uppercase tracking-[0.12em] text-[#78817B]">
                Model
              </span>
              <input
                value={form.model}
                onChange={(event) => setForm({ ...form, model: event.target.value })}
                className="field mt-1 w-full py-1.5 font-mono text-[11px]"
              />
            </label>
            <label className="block">
              <span className="text-[10px] uppercase tracking-[0.12em] text-[#78817B]">
                Fallback model
              </span>
              <input
                value={form.fallback_model}
                onChange={(event) => setForm({ ...form, fallback_model: event.target.value })}
                className="field mt-1 w-full py-1.5 font-mono text-[11px]"
              />
            </label>
          </div>

          <div className="grid gap-2 sm:grid-cols-2">
            <Toggle
              label="Auto-draft GD"
              checked={form.auto_gd_draft}
              onChange={(value) => setForm({ ...form, auto_gd_draft: value })}
            />
            <Toggle
              label="Auto check-in"
              checked={form.auto_checkin}
              onChange={(value) => setForm({ ...form, auto_checkin: value })}
            />
            <Toggle
              label="Auto-call emergency contact"
              checked={form.auto_emergency_contact}
              onChange={(value) => setForm({ ...form, auto_emergency_contact: value })}
            />
            <Toggle
              label="Notify admins"
              checked={form.notify_admins}
              onChange={(value) => setForm({ ...form, notify_admins: value })}
            />
            <div className="flex items-center rounded-lg border border-[#1F2421]/10 bg-[#F0F1EE] px-3 py-2">
              <span className="text-[10px] text-[#78817B]">
                Paid fallback & location ping are locked off.
              </span>
            </div>
            <div className="rounded-lg border border-[#B94444]/20 bg-[#B94444]/[0.04] px-3 py-2 sm:col-span-2">
              <p className="text-[10px] font-semibold uppercase tracking-[0.12em] text-[#8C2F2F]">
                Emergency contact escalation · opt-in
              </p>
              <p className="mt-1 text-[10px] leading-relaxed text-[#5F6862]">
                When armed and enabled, new critical events can place a real call and SMS with an
                expiring draft case-file PDF to the consented primary contact. It never files an
                official GD and only runs once per incident/contact.
              </p>
              <p className="mt-1 font-mono text-[9px] tabular-nums text-[#78817B]">
                Provider: {status.emergency_contact_provider?.provider ?? "unknown"} ·{" "}
                {status.emergency_contact_provider?.configured
                  ? "configured"
                  : "not fully configured"}
                {status.emergency_contact_provider?.detail
                  ? ` — ${status.emergency_contact_provider.detail}`
                  : ""}
              </p>
              {form.auto_emergency_contact && (
                <p className="mt-1 text-[10px] font-semibold text-[#9E3B3B]">
                  Enabled: verify the contacted person and provider before arming.
                </p>
              )}
            </div>
          </div>

          <div className="grid gap-2 sm:grid-cols-3">
            <NumberField
              label="Tokens / day"
              value={form.daily_token_budget}
              min={1000}
              max={2_000_000}
              onChange={(value) => setForm({ ...form, daily_token_budget: value })}
            />
            <NumberField
              label="Calls / day"
              value={form.daily_call_budget}
              min={1}
              max={1000}
              onChange={(value) => setForm({ ...form, daily_call_budget: value })}
            />
            <NumberField
              label="Min interval (s)"
              value={form.min_llm_interval_seconds}
              min={0}
              max={3600}
              onChange={(value) => setForm({ ...form, min_llm_interval_seconds: value })}
            />
            <NumberField
              label="Actions / hour"
              value={form.max_actions_per_hour}
              min={1}
              max={100}
              onChange={(value) => setForm({ ...form, max_actions_per_hour: value })}
            />
            <NumberField
              label="Device cooldown (m)"
              value={form.device_cooldown_minutes}
              min={1}
              max={1440}
              onChange={(value) => setForm({ ...form, device_cooldown_minutes: value })}
            />
            <NumberField
              label="Offline after (m)"
              value={form.offline_threshold_minutes}
              min={5}
              max={1440}
              onChange={(value) => setForm({ ...form, offline_threshold_minutes: value })}
            />
          </div>

          <div className="flex flex-wrap items-center justify-between gap-2">
            <NumberField
              label="Cycle tabs (s)"
              value={form.takeover_cycle_seconds}
              min={5}
              max={120}
              onChange={(value) => setForm({ ...form, takeover_cycle_seconds: value })}
            />
            <button
              onClick={save}
              disabled={saving}
              className="btn-primary px-4 py-1.5 text-xs disabled:opacity-60"
            >
              {saving ? "Saving…" : "Save settings"}
            </button>
          </div>

          {notice && <p className="text-[11px] text-[#4E6351]">{notice}</p>}
          {error && <p className="text-[11px] text-[#9E3B3B]">{error}</p>}
          <p className="font-mono text-[9px] tabular-nums text-[#A9AFA9]">
            Free tier caps: {usage.free_requests_per_day ?? "—"} req/day
            {usage.free_tokens_per_day ? ` · ${compact(usage.free_tokens_per_day)} tok/day` : ""}
            {usage.free_requests_per_minute
              ? ` · ${usage.free_requests_per_minute} req/min`
              : ""}
            . Budgets reset at the provider&apos;s daily boundary.
          </p>
        </div>
      </div>
    </section>
  );
}
