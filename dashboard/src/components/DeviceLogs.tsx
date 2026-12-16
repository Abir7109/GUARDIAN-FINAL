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

function levelBadgeClass(level: string) {
  switch (level) {
    case "error":
      return "border-danger/25 bg-danger-soft text-danger-fg";
    case "warn":
      return "border-warning/25 bg-warning-soft text-warning-fg";
    case "debug":
      return "border-line bg-subtle text-muted";
    default:
      return "border-success/25 bg-success-soft text-success-fg";
  }
}

function levelRowClass(level: string) {
  switch (level) {
    case "error":
      return "border-danger/30 bg-danger-soft/40";
    case "warn":
      return "border-warning/25 bg-warning-soft/30";
    default:
      return "border-line bg-surface";
  }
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

  return (
    <div className="space-y-5">
      <div className="panel flex flex-wrap items-center justify-between gap-3 p-4">
        <div className="flex items-start gap-3">
          <div className="grid h-9 w-9 shrink-0 place-items-center rounded-xl bg-brand-soft text-brand-strong">
            <ScrollText className="h-4 w-4" />
          </div>
          <div>
            <h2 className="text-sm font-semibold text-ink">Tester Device Logs</h2>
            <p className="text-xs text-muted">
              Live stream from tester APKs • refreshes every {POLL_MS / 1000}s while visible
            </p>
          </div>
        </div>
        <div className="flex flex-wrap items-center gap-2 text-xs">
          <span className="flex items-center gap-1.5 rounded-full border border-line bg-subtle px-2.5 py-1 text-muted">
            <span className="relative flex h-1.5 w-1.5">
              {!paused && (
                <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-success opacity-60" />
              )}
              <span
                className={`relative inline-flex h-1.5 w-1.5 rounded-full ${
                  paused ? "bg-warning" : "bg-success"
                }`}
              />
            </span>
            {paused ? "Paused" : "Live"}
          </span>
          <span className="rounded-full border border-line bg-subtle px-2.5 py-1 font-mono text-ink">
            {logs.length} shown
          </span>
          <span className="rounded-full border border-danger/25 bg-danger-soft px-2.5 py-1 font-semibold text-danger-fg">
            {counts.error} errors
          </span>
          <span className="rounded-full border border-warning/25 bg-warning-soft px-2.5 py-1 font-semibold text-warning-fg">
            {counts.warn} warnings
          </span>
          {lastUpdated && <span className="text-xs text-muted">updated {lastUpdated}</span>}
        </div>
      </div>

      <div className="panel grid gap-3 p-4 lg:grid-cols-12">
        <label className="block text-xs font-medium text-muted lg:col-span-2">
          Level
          <select
            value={level}
            onChange={(event) => setLevel(event.target.value)}
            className="field mt-1.5 h-9 min-h-0 py-1.5"
          >
            {LEVELS.map((option) => (
              <option key={option} value={option}>
                {option === "all" ? "All levels" : option}
              </option>
            ))}
          </select>
        </label>
        <label className="block text-xs font-medium text-muted lg:col-span-3">
          Tester
          <input
            value={testerInput}
            onChange={(event) => setTesterInput(event.target.value)}
            placeholder="e.g. rafi"
            list="device-log-testers"
            className="field mt-1.5 h-9 min-h-0 py-1.5"
          />
          <datalist id="device-log-testers">
            {knownTesters.map((name) => (
              <option key={name} value={name} />
            ))}
          </datalist>
        </label>
        <label className="block text-xs font-medium text-muted lg:col-span-3">
          Device
          <input
            value={deviceInput}
            onChange={(event) => setDeviceInput(event.target.value)}
            placeholder="device id"
            list="device-log-devices"
            className="field mt-1.5 h-9 min-h-0 py-1.5 font-mono"
          />
          <datalist id="device-log-devices">
            {knownDevices.map(([id, label]) => (
              <option key={id} value={id}>
                {label}
              </option>
            ))}
          </datalist>
        </label>
        <label className="block text-xs font-medium text-muted lg:col-span-2">
          Tag
          <input
            value={tagInput}
            onChange={(event) => setTagInput(event.target.value)}
            placeholder="e.g. guard.trigger"
            className="field mt-1.5 h-9 min-h-0 py-1.5 font-mono"
          />
        </label>
        <div className="flex flex-wrap items-end gap-2 lg:col-span-2">
          <button
            type="button"
            onClick={() => setPaused((current) => !current)}
            className={paused ? "btn-soft h-9" : "btn-ghost h-9 border border-line bg-surface"}
          >
            {paused ? <Play className="h-3.5 w-3.5" /> : <Pause className="h-3.5 w-3.5" />}
            {paused ? "Resume" : "Pause"}
          </button>
          <button
            type="button"
            onClick={() => void loadRef.current(true)}
            disabled={loading}
            className="btn-ghost h-9 border border-line bg-surface"
          >
            <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
            Refresh
          </button>
        </div>
      </div>

      <div className="flex flex-wrap items-center justify-between gap-2">
        <div className="flex flex-wrap gap-2">
          <button type="button" onClick={() => void copyVisibleLogs()} className="btn-soft h-9">
            <ClipboardCopy className="h-3.5 w-3.5" /> Copy visible
          </button>
          {isAdmin && (
            <button type="button" onClick={() => setClearOpen(true)} className="btn-danger-soft h-9">
              <Trash2 className="h-3.5 w-3.5" /> Clear stored logs
            </button>
          )}
        </div>
        {serverTime && (
          <span className="font-mono text-xs text-muted">
            server {new Date(serverTime).toLocaleString()}
          </span>
        )}
      </div>

      {error && (
        <div className="rounded-xl border border-danger/25 bg-danger-soft px-3 py-2 text-sm text-danger-fg">
          {error}
        </div>
      )}
      {notice && (
        <div className="rounded-xl border border-success/25 bg-success-soft px-3 py-2 text-sm text-success-fg">
          {notice}
        </div>
      )}

      {loading && logs.length === 0 ? (
        <div className="panel flex items-center gap-2 p-6 text-sm text-muted">
          <RefreshCw className="h-4 w-4 animate-spin text-brand" /> Loading tester logs...
        </div>
      ) : logs.length === 0 ? (
        <div className="panel space-y-2 p-6 text-sm text-muted">
          <p className="font-semibold text-ink">No tester logs yet.</p>
          <p>
            Ask the tester to open Guard, save their tester name in the diagnostics card, and tap
            “Send logs now”. Logs also upload automatically every 10 seconds after app activity.
          </p>
          <p className="text-xs">
            Uploads use the anonymous <span className="font-mono">X-Guard-Log-Key</span>; no user
            account is required.
          </p>
        </div>
      ) : (
        <div className="space-y-2">
          {logs.map((entry) => (
            <div
              key={entry.id}
              className={`rounded-xl border px-4 py-3 ${levelRowClass(entry.level)}`}
            >
              <div className="flex flex-wrap items-start justify-between gap-2">
                <div className="flex flex-wrap items-center gap-2 text-xs">
                  <span
                    className={`rounded-full border px-2 py-0.5 font-mono font-semibold uppercase ${levelBadgeClass(
                      entry.level
                    )}`}
                  >
                    {entry.level}
                  </span>
                  <span className="font-mono font-medium text-brand-strong">{entry.tag}</span>
                  <span className="text-muted">{new Date(entry.occurred_at).toLocaleString()}</span>
                  {entry.tester_name && (
                    <span className="rounded-full border border-line bg-surface px-2 py-0.5 font-medium text-ink">
                      {entry.tester_name}
                    </span>
                  )}
                  <span className="font-mono text-muted">
                    {entry.device_label || entry.device_id.slice(0, 14)}
                  </span>
                  {entry.app_version && <span className="text-muted">v{entry.app_version}</span>}
                </div>
                <span className="font-mono text-xs text-muted">
                  recv {new Date(entry.received_at).toLocaleTimeString()}
                </span>
              </div>
              <p className="mt-1.5 whitespace-pre-wrap break-words font-mono text-xs leading-relaxed text-ink">
                {entry.message}
              </p>
              {Object.keys(entry.metadata || {}).length > 0 && (
                <details className="mt-1.5">
                  <summary className="cursor-pointer text-xs font-medium text-muted hover:text-ink">
                    metadata ({Object.keys(entry.metadata).length})
                  </summary>
                  <pre className="mt-1 overflow-x-auto whitespace-pre-wrap rounded-lg border border-line bg-subtle p-2 font-mono text-xs text-muted">
                    {JSON.stringify(entry.metadata, null, 2)}
                  </pre>
                </details>
              )}
            </div>
          ))}
        </div>
      )}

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
