"use client";

import { useEffect, useMemo, useRef, useState } from "react";
import {
  ClipboardCopy,
  Pause,
  Play,
  RefreshCw,
  ScrollText,
  Trash2,
} from "lucide-react";
import {
  DeviceLogEntry,
  DeviceLogTailResponse,
  apiFetch,
} from "@/lib/api";
import { ConfirmDialog } from "@/components/admin/ui";

const POLL_MS = 2500;
const MAX_LOGS = 1500;
const LEVELS = ["all", "debug", "info", "warn", "error"] as const;

type Props = {
  token: string;
  isAdmin: boolean;
};

const LEVEL_STYLES: Record<string, { badge: string; accent: string; dot: string }> = {
  error: {
    badge: "border-danger/25 bg-danger-soft text-danger-fg",
    accent: "border-l-danger/70",
    dot: "bg-danger",
  },
  warn: {
    badge: "border-warning/25 bg-warning-soft text-warning-fg",
    accent: "border-l-warning/70",
    dot: "bg-warning",
  },
  debug: {
    badge: "border-line bg-subtle text-muted",
    accent: "border-l-line",
    dot: "bg-muted",
  },
  info: {
    badge: "border-success/25 bg-success-soft text-success-fg",
    accent: "border-l-success/60",
    dot: "bg-success",
  },
};

function styleFor(level: string) {
  return LEVEL_STYLES[level] ?? LEVEL_STYLES.info;
}

function latestReceivedAt(logs: DeviceLogEntry[], fallback: string) {
  return logs.reduce<string>((max, entry) => {
    if (!max) return entry.received_at;
    return new Date(entry.received_at).getTime() > new Date(max).getTime()
      ? entry.received_at
      : max;
  }, fallback);
}

export default function DeviceLogs({ token, isAdmin }: Props) {
  const [logs, setLogs] = useState<DeviceLogEntry[]>([]);
  const [level, setLevel] = useState<string>("all");
  const [testerInput, setTesterInput] = useState<string>("");
  const [tester, setTester] = useState<string>("");
  const [deviceInput, setDeviceInput] = useState<string>("");
  const [deviceId, setDeviceId] = useState<string>("");
  const [tagInput, setTagInput] = useState<string>("");
  const [tag, setTag] = useState<string>("");
  const [paused, setPaused] = useState<boolean>(false);
  const [loading, setLoading] = useState<boolean>(true);
  const [error, setError] = useState<string>("");
  const [notice, setNotice] = useState<string>("");
  const [lastUpdated, setLastUpdated] = useState<string>("");
  const [serverTime, setServerTime] = useState<string>("");
  const [reloadNonce, setReloadNonce] = useState<number>(0);
  const [clearOpen, setClearOpen] = useState<boolean>(false);
  const [clearing, setClearing] = useState<boolean>(false);

  const pausedRef = useRef(paused);
  pausedRef.current = paused;
  const loadRef = useRef<(reset: boolean) => Promise<void>>(async () => {});

  useEffect(() => {
    const timeout = window.setTimeout(() => setTester(testerInput.trim()), 400);
    return () => window.clearTimeout(timeout);
  }, [testerInput]);

  useEffect(() => {
    const timeout = window.setTimeout(() => setTag(tagInput.trim()), 400);
    return () => window.clearTimeout(timeout);
  }, [tagInput]);

  useEffect(() => {
    const timeout = window.setTimeout(() => setDeviceId(deviceInput.trim()), 400);
    return () => window.clearTimeout(timeout);
  }, [deviceInput]);

  useEffect(() => {
    if (!token) return;
    let cancelled = false;
    let inFlight = false;
    let cursor = "";

    const load = async (reset: boolean) => {
      if (cancelled || inFlight) return;
      if (!reset && pausedRef.current) return;
      if (!reset && document.hidden) return;
      inFlight = true;
      if (reset) setLoading(true);
      try {
        const params = new URLSearchParams({ limit: "300" });
        if (!reset && cursor) params.set("after", cursor);
        if (level !== "all") params.set("level", level);
        if (tester) params.set("tester", tester);
        if (deviceId) params.set("device_id", deviceId);
        if (tag) params.set("tag", tag);
        const res = await apiFetch<DeviceLogTailResponse>(
          `/diagnostics/logs?${params.toString()}`,
          {},
          token
        );
        if (cancelled) return;
        const latest = latestReceivedAt(res.logs, "");
        if (reset) {
          cursor = latest || res.server_time;
          setLogs(res.logs.slice(0, MAX_LOGS));
        } else {
          cursor = latest || cursor || res.server_time;
          if (res.logs.length > 0) {
            setLogs((current) => {
              const known = new Set(current.map((entry) => entry.id));
              const fresh = res.logs.filter((entry) => !known.has(entry.id));
              if (fresh.length === 0) return current;
              return [...fresh, ...current].slice(0, MAX_LOGS);
            });
          }
        }
        setServerTime(res.server_time);
        setLastUpdated(new Date().toLocaleTimeString());
        setError("");
      } catch (err) {
        if (!cancelled) {
          setError(err instanceof Error ? err.message : "Failed to load tester logs");
        }
      } finally {
        if (!cancelled) setLoading(false);
        inFlight = false;
      }
    };

    loadRef.current = load;
    setLogs([]);
    setError("");
    setLoading(true);
    void load(true);
    const interval = window.setInterval(() => {
      void load(false);
    }, POLL_MS);
    return () => {
      cancelled = true;
      window.clearInterval(interval);
      loadRef.current = async () => {};
    };
  }, [token, level, tester, deviceId, tag, reloadNonce]);

  const counts = useMemo(() => {
    const result = { debug: 0, info: 0, warn: 0, error: 0 };
    for (const entry of logs) {
      if (entry.level in result) {
        result[entry.level] += 1;
      }
    }
    return result;
  }, [logs]);

  const knownDevices = useMemo(() => {
    const map = new Map<string, string>();
    for (const entry of logs) {
      if (!map.has(entry.device_id)) {
        map.set(
          entry.device_id,
          entry.device_label || entry.device_id.slice(0, 16)
        );
      }
    }
    return Array.from(map.entries());
  }, [logs]);

  const knownTesters = useMemo(() => {
    const set = new Set<string>();
    for (const entry of logs) {
      if (entry.tester_name) set.add(entry.tester_name);
    }
    return Array.from(set);
  }, [logs]);

  const hasFilters = Boolean(tester || deviceId || tag || level !== "all");

  async function clearLogs() {
    if (!isAdmin || clearing) return;
    setClearing(true);
    setError("");
    setNotice("");
    try {
      const params = new URLSearchParams();
      if (tester) params.set("tester", tester);
      if (deviceId) params.set("device_id", deviceId);
      const query = params.toString();
      const res = await apiFetch<{ deleted: number }>(
        `/diagnostics/logs${query ? `?${query}` : ""}`,
        { method: "DELETE" },
        token
      );
      setLogs([]);
      setNotice(`Deleted ${res.deleted} stored log entries.`);
      setClearOpen(false);
      setReloadNonce((current) => current + 1);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to clear tester logs");
    } finally {
      setClearing(false);
    }
  }

  async function copyVisibleLogs() {
    if (logs.length === 0) {
      setNotice("No logs to copy yet.");
      return;
    }
    const text = logs
      .slice()
      .reverse()
      .map((entry) => {
        const who = [entry.tester_name, entry.device_label || entry.device_id]
          .filter(Boolean)
          .join(" / ");
        return `${entry.occurred_at} ${entry.level.toUpperCase()} [${entry.tag}] ${who}: ${entry.message}`;
      })
      .join("\n");
    try {
      await navigator.clipboard.writeText(text);
      setNotice(`Copied ${logs.length} log lines to clipboard.`);
    } catch {
      setError("Clipboard access was blocked by the browser.");
    }
  }

  function resetFilters() {
    setLevel("all");
    setTesterInput("");
    setTester("");
    setDeviceInput("");
    setDeviceId("");
    setTagInput("");
    setTag("");
  }

  return (
    <div className="space-y-4">
      <section className="panel overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-3 border-b border-line px-4 py-3">
          <div className="flex flex-wrap items-center gap-2 text-xs">
            <span className="inline-flex items-center gap-2 rounded-full border border-line bg-subtle px-2.5 py-1 font-medium text-ink">
              <span className="relative flex h-2 w-2">
                {!paused && (
                  <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-success opacity-60" />
                )}
                <span
                  className={`relative inline-flex h-2 w-2 rounded-full ${
                    paused ? "bg-warning" : "bg-success"
                  }`}
                />
              </span>
              {paused ? "Paused" : "Live"}
            </span>
            <span className="rounded-full border border-line bg-subtle px-2.5 py-1 tabular text-muted">
              {logs.length} in buffer
            </span>
            {lastUpdated && <span className="text-muted">updated {lastUpdated}</span>}
            {hasFilters && (
              <button type="button" className="btn-ghost h-7 px-2 text-xs text-brand-strong" onClick={resetFilters}>
                Clear filters
              </button>
            )}
          </div>
          <div className="flex flex-wrap items-center gap-1.5">
            <button type="button" onClick={() => void copyVisibleLogs()} className="btn-ghost h-8 border border-line px-2 text-xs">
              <ClipboardCopy className="h-3.5 w-3.5" /> Copy
            </button>
            <button
              type="button"
              onClick={() => setPaused((current) => !current)}
              className="btn-ghost h-8 border border-line px-2 text-xs"
              aria-pressed={paused}
            >
              {paused ? <Play className="h-3.5 w-3.5" /> : <Pause className="h-3.5 w-3.5" />}
              {paused ? "Resume" : "Pause"}
            </button>
            <button
              type="button"
              onClick={() => void loadRef.current(true)}
              disabled={loading}
              className="btn-ghost h-8 border border-line px-2 text-xs"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
              Refresh
            </button>
            {isAdmin && (
              <button type="button" onClick={() => setClearOpen(true)} className="btn-danger-soft h-8 px-2 text-xs">
                <Trash2 className="h-3.5 w-3.5" /> Clear stored
              </button>
            )}
          </div>
        </div>

        <div className="flex flex-wrap items-center gap-1.5 border-b border-line bg-subtle/40 px-3 py-2">
          {LEVELS.map((option) => {
            const active = level === option;
            const count =
              option === "all"
                ? logs.length
                : counts[option as keyof typeof counts] ?? 0;
            return (
              <button
                key={option}
                type="button"
                onClick={() => setLevel(option)}
                aria-pressed={active}
                className={`inline-flex items-center gap-1.5 rounded-full border px-2.5 py-1 text-xs font-semibold transition ${
                  active
                    ? option === "all"
                      ? "border-brand/25 bg-brand-soft text-brand-strong"
                      : styleFor(option).badge
                    : "border-line bg-surface text-muted hover:text-ink"
                }`}
              >
                {option !== "all" && <span className={`h-1.5 w-1.5 rounded-full ${styleFor(option).dot}`} />}
                {option === "all" ? "All levels" : option.toUpperCase()}
                <span className="tabular opacity-70">{count}</span>
              </button>
            );
          })}
          <span className="ml-auto hidden text-xs text-muted sm:inline">Level filters apply to the live query.</span>
        </div>

        <div className="grid gap-2 p-3 md:grid-cols-3">
          <label className="block text-xs font-medium text-muted">
            Tester
            <input
              value={testerInput}
              onChange={(event) => setTesterInput(event.target.value)}
              placeholder="e.g. rafi"
              list="device-log-testers"
              className="field mt-1 h-9 min-h-0 py-1.5"
            />
            <datalist id="device-log-testers">
              {knownTesters.map((name) => (
                <option key={name} value={name} />
              ))}
            </datalist>
          </label>
          <label className="block text-xs font-medium text-muted">
            Device
            <input
              value={deviceInput}
              onChange={(event) => setDeviceInput(event.target.value)}
              placeholder="device id"
              list="device-log-devices"
              className="field mt-1 h-9 min-h-0 py-1.5 font-mono"
            />
            <datalist id="device-log-devices">
              {knownDevices.map(([id, label]) => (
                <option key={id} value={id}>
                  {label}
                </option>
              ))}
            </datalist>
          </label>
          <label className="block text-xs font-medium text-muted">
            Tag
            <input
              value={tagInput}
              onChange={(event) => setTagInput(event.target.value)}
              placeholder="e.g. guard.trigger"
              className="field mt-1 h-9 min-h-0 py-1.5 font-mono"
            />
          </label>
        </div>
      </section>

      {error && (
        <div className="flex items-start gap-2 rounded-xl border border-danger/25 bg-danger-soft px-3 py-2 text-sm text-danger-fg">
          <span className="mt-0.5 h-1.5 w-1.5 shrink-0 rounded-full bg-danger" />
          {error}
        </div>
      )}
      {notice && (
        <div className="flex items-start gap-2 rounded-xl border border-success/25 bg-success-soft px-3 py-2 text-sm text-success-fg">
          <span className="mt-0.5 h-1.5 w-1.5 shrink-0 rounded-full bg-success" />
          {notice}
        </div>
      )}

      <section className="panel overflow-hidden">
        <div className="flex flex-wrap items-center justify-between gap-2 border-b border-line px-4 py-2.5">
          <h2 className="flex items-center gap-2 text-sm font-semibold text-ink">
            <ScrollText className="h-4 w-4 text-brand" />
            Stream
            <span className="rounded-full border border-line bg-subtle px-2 py-0.5 text-xs font-medium tabular text-muted">
              newest first
            </span>
          </h2>
          {serverTime && (
            <span className="font-mono text-xs text-muted">
              server {new Date(serverTime).toLocaleString()}
            </span>
          )}
        </div>

        {loading && logs.length === 0 ? (
          <div className="flex items-center gap-2 px-4 py-10 text-sm text-muted">
            <RefreshCw className="h-4 w-4 animate-spin text-brand" /> Loading tester logs…
          </div>
        ) : logs.length === 0 ? (
          <div className="px-5 py-10 text-center">
            <div className="mx-auto grid h-10 w-10 place-items-center rounded-xl bg-subtle text-muted">
              <ScrollText className="h-5 w-5" />
            </div>
            <p className="mt-3 text-sm font-semibold text-ink">No tester logs in this view</p>
            <p className="mx-auto mt-1 max-w-lg text-xs leading-5 text-muted">
              Ask the tester to open Guard, save a tester name in diagnostics, and tap “Send logs now”.
              Logs also upload automatically every 10 seconds after app activity.
            </p>
            {hasFilters && (
              <button type="button" className="btn-soft mt-3 h-8 text-xs" onClick={resetFilters}>
                Clear filters
              </button>
            )}
          </div>
        ) : (
          <div className="max-h-[calc(100vh-25rem)] min-h-[20rem] overflow-y-auto thin-scrollbar">
            {logs.map((entry) => {
              const style = styleFor(entry.level);
              const metadataCount = Object.keys(entry.metadata || {}).length;
              return (
                <article
                  key={entry.id}
                  className={`border-b border-l-2 border-line px-3 py-2 transition last:border-b-0 hover:bg-subtle/35 ${style.accent}`}
                >
                  <div className="flex flex-wrap items-center gap-x-2 gap-y-1">
                    <span className="font-mono text-xs tabular text-muted">
                      {new Date(entry.occurred_at).toLocaleTimeString()}
                    </span>
                    <span className={`rounded-full border px-1.5 py-0.5 font-mono text-xs font-semibold uppercase ${style.badge}`}>
                      {entry.level}
                    </span>
                    <span className="font-mono text-xs font-semibold text-brand-strong">{entry.tag}</span>
                    {entry.tester_name && (
                      <span className="rounded-full border border-line bg-surface px-1.5 py-0.5 text-xs font-medium text-ink">
                        {entry.tester_name}
                      </span>
                    )}
                    <span className="font-mono text-xs text-muted">
                      {entry.device_label || entry.device_id.slice(0, 14)}
                    </span>
                    {entry.app_version && <span className="text-xs text-muted">v{entry.app_version}</span>}
                    <span className="ml-auto font-mono text-xs text-muted">
                      recv {new Date(entry.received_at).toLocaleTimeString()}
                    </span>
                  </div>
                  <p className="mt-1 whitespace-pre-wrap break-words font-mono text-xs leading-relaxed text-ink">
                    {entry.message}
                  </p>
                  {metadataCount > 0 && (
                    <details className="mt-1">
                      <summary className="cursor-pointer select-none text-xs font-medium text-muted hover:text-ink">
                        Details ({metadataCount})
                      </summary>
                      <pre className="mt-1 overflow-x-auto whitespace-pre-wrap rounded-lg border border-line bg-subtle p-2 font-mono text-xs text-muted">
                        {JSON.stringify(entry.metadata, null, 2)}
                      </pre>
                    </details>
                  )}
                </article>
              );
            })}
          </div>
        )}
      </section>

      <ConfirmDialog
        open={clearOpen}
        onClose={() => {
          if (!clearing) setClearOpen(false);
        }}
        title="Clear stored tester logs?"
        description="Permanently deletes stored tester logs matching the current tester and device filters. The live stream keeps running."
        confirmLabel="Delete stored logs"
        tone="danger"
        busy={clearing}
        error={error}
        onConfirm={() => void clearLogs()}
      />
    </div>
  );
}
