"use client";

import {
  Activity,
  FileText,
  Pause,
  PhoneCall,
  Send,
  Shield,
  Siren,
  Sparkles,
} from "lucide-react";
import type { AutopilotActivity, AutopilotStatus } from "@/lib/api";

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
  const secs = total % 60;
  if (hours > 0) return `${hours}h ${String(mins).padStart(2, "0")}m`;
  return `${mins}m ${String(secs).padStart(2, "0")}s`;
}

function activityIcon(kind: string) {
  switch (kind) {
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
    case "error":
      return <Siren className="h-3.5 w-3.5" strokeWidth={1.75} />;
    default:
      return <Activity className="h-3.5 w-3.5" strokeWidth={1.75} />;
  }
}

function activityTone(status: AutopilotActivity["status"]): string {
  if (status === "success") return "bg-[#5F7562]";
  if (status === "warning" || status === "error") return "bg-[#B94444]";
  return "bg-[#1F2421]/30";
}

function Meter({
  label,
  value,
  cap,
}: {
  label: string;
  value: number;
  cap: number;
}) {
  const pct = cap > 0 ? Math.min(100, Math.round((value / cap) * 100)) : 0;
  const over = cap > 0 && value >= cap;
  return (
    <div>
      <div className="flex items-baseline justify-between">
        <span className="text-[10px] uppercase tracking-[0.12em] text-[#78817B]">
          {label}
        </span>
        <span className="font-mono text-[10px] tabular-nums text-[#2C322E]">
          {compact(value)} / {compact(cap)}
        </span>
      </div>
      <div className="mt-1 h-1 overflow-hidden rounded-full bg-[#1F2421]/10">
        <div
          className={`h-full rounded-full ${over ? "bg-[#B94444]" : "bg-[#5F7562]"}`}
          style={{ width: `${pct}%` }}
        />
      </div>
    </div>
  );
}

export default function AutopilotHUD({
  status,
  focus,
  paused,
  busy,
  onDisarm,
}: {
  status: AutopilotStatus;
  focus: string;
  paused: boolean;
  busy: boolean;
  onDisarm: () => void;
}) {
  const recent = status.activity.slice(0, 8);
  const usage = status.usage;
  return (
    <section className="panel mb-5 overflow-hidden">
      <div className="flex flex-wrap items-center justify-between gap-3 border-b border-[#1F2421]/10 bg-[#5F7562]/[0.06] px-4 py-3">
        <div className="flex flex-wrap items-center gap-2.5">
          <span className="relative flex h-2 w-2">
            <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-[#5F7562]/40" />
            <span className="relative inline-flex h-2 w-2 rounded-full bg-[#5F7562]" />
          </span>
          <span className="text-xs font-semibold text-[#1F2421]">Autopilot on duty</span>
          <span className="font-mono text-[10px] tabular-nums text-[#78817B]">
            {duration(status.elapsed_seconds)}
          </span>
          <span className="h-3 w-px bg-[#1F2421]/15" />
          <span className="text-[10px] text-[#5F6862]">
            Watching <span className="font-medium text-[#2C322E]">{focus}</span>
          </span>
          {paused && (
            <span className="inline-flex items-center gap-1 text-[10px] text-[#78817B]">
              <Pause className="h-3 w-3" strokeWidth={1.75} />
              cycling paused
            </span>
          )}
        </div>
        <button
          onClick={onDisarm}
          disabled={busy}
          className="rounded-lg border border-[#1F2421]/20 bg-[#FCFCFA] px-3 py-1.5 text-[11px] font-semibold text-[#2C322E] transition hover:border-[#1F2421]/40 disabled:opacity-50"
        >
          {busy ? "Returning control…" : "Resume control"}
        </button>
      </div>

      <div className="grid gap-4 p-4 lg:grid-cols-[1.25fr_1fr]">
        <div className="space-y-3">
          <div className="grid gap-3 sm:grid-cols-3">
            <Meter label="LLM calls today" value={usage.calls_today} cap={usage.calls_cap} />
            <Meter label="Tokens today" value={usage.tokens_today} cap={usage.tokens_cap} />
            <div>
              <div className="flex items-baseline justify-between">
                <span className="text-[10px] uppercase tracking-[0.12em] text-[#78817B]">
                  Free quota
                </span>
                <span className="font-mono text-[10px] tabular-nums text-[#2C322E]">
                  {usage.provider_calls_today}/{usage.free_requests_per_day ?? "—"} req
                </span>
              </div>
              <div className="mt-1 h-1 overflow-hidden rounded-full bg-[#1F2421]/10">
                <div
                  className="h-full rounded-full bg-[#5F7562]"
                  style={{
                    width: `${
                      usage.free_requests_per_day
                        ? Math.min(
                            100,
                            Math.round(
                              (usage.provider_calls_today / usage.free_requests_per_day) * 100
                            )
                          )
                        : 0
                    }%`,
                  }}
                />
              </div>
            </div>
          </div>
          <p className="font-mono text-[10px] tabular-nums text-[#78817B]">
            {usage.provider} · {status.config.model} · {usage.actions_last_hour}/
            {usage.actions_cap} actions last hour · {status.counts_since_engage.gd_draft ?? 0} GD
            drafts · {status.counts_since_engage.checkin ?? 0} check-ins ·{" "}
            {status.counts_since_engage.emergency_contact ?? 0} contact escalations
          </p>
          {usage.budget_block_reason && (
            <p className="rounded-lg border border-[#B94444]/25 bg-[#B94444]/[0.06] px-2.5 py-1.5 text-[10px] text-[#9E3B3B]">
              Deterministic mode: {usage.budget_block_reason}
            </p>
          )}
        </div>

        <div>
          <p className="text-[10px] uppercase tracking-[0.12em] text-[#78817B]">Live activity</p>
          {recent.length === 0 ? (
            <p className="mt-2 text-[11px] text-[#78817B]">
              Armed and watching. Actions appear here as events arrive.
            </p>
          ) : (
            <ul className="mt-2 space-y-2">
              {recent.map((entry) => (
                <li key={entry.id} className="flex items-start gap-2">
                  <span className={`mt-1 h-1.5 w-1.5 rounded-full ${activityTone(entry.status)}`} />
                  <span className="mt-0.5 text-[#5F6862]">{activityIcon(entry.kind)}</span>
                  <div className="min-w-0">
                    <p className="truncate text-[11px] font-medium text-[#2C322E]">{entry.title}</p>
                    <p className="font-mono text-[9px] tabular-nums text-[#A9AFA9]">
                      {new Date(entry.created_at).toLocaleTimeString([], {
                        hour: "2-digit",
                        minute: "2-digit",
                      })}
                      {entry.tokens_used > 0 ? ` · ${compact(entry.tokens_used)} tok` : ""}
                    </p>
                  </div>
                </li>
              ))}
            </ul>
          )}
        </div>
      </div>
    </section>
  );
}
