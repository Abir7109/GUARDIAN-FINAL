"use client";

import React, { useCallback, useEffect, useRef, useState } from "react";
import {
  AlertTriangle,
  Bell,
  CheckCheck,
  CheckCircle2,
  Info,
  RefreshCw,
} from "lucide-react";
import {
  apiFetch,
  type AdminAlert,
  type AdminAlertListResponse,
} from "@/lib/api";
import { classNames, formatDateTime, relativeTime } from "@/lib/admin-ui";

export default function AlertBox({
  token,
  refreshSignal,
  onOpenGuard,
}: {
  token: string;
  refreshSignal?: number;
  onOpenGuard?: (deviceId: string) => void;
}) {
  const [open, setOpen] = useState(false);
  const [alerts, setAlerts] = useState<AdminAlert[]>([]);
  const [unread, setUnread] = useState(0);
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [busyId, setBusyId] = useState("");
  const rootRef = useRef<HTMLDivElement | null>(null);

  const load = useCallback(
    async (silent = false) => {
      if (!token) return;
      if (!silent) setLoading(true);
      try {
        const data = await apiFetch<AdminAlertListResponse>(
          "/admin/alerts?limit=50",
          {},
          token
        );
        setAlerts(Array.isArray(data.items) ? data.items : []);
        setUnread(Number(data.unread) || 0);
        setError("");
      } catch (err) {
        setError(
          err instanceof Error
            ? `Notification check failed: ${err.message}`
            : "Could not load notifications"
        );
      } finally {
        if (!silent) setLoading(false);
      }
    },
    [token]
  );

  useEffect(() => {
    if (!token) {
      setAlerts([]);
      setUnread(0);
      return;
    }
    void load(true);
    const interval = window.setInterval(() => {
      if (!document.hidden) void load(true);
    }, 25000);
    return () => window.clearInterval(interval);
  }, [token, load]);

  useEffect(() => {
    if (!token || refreshSignal === undefined) return;
    void load(true);
  }, [token, refreshSignal, load]);

  useEffect(() => {
    if (!open) return;
    void load(true);
    const onPointerDown = (event: MouseEvent | TouchEvent) => {
      if (rootRef.current && !rootRef.current.contains(event.target as Node)) {
        setOpen(false);
      }
    };
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") setOpen(false);
    };
    document.addEventListener("mousedown", onPointerDown);
    document.addEventListener("touchstart", onPointerDown);
    document.addEventListener("keydown", onKeyDown);
    return () => {
      document.removeEventListener("mousedown", onPointerDown);
      document.removeEventListener("touchstart", onPointerDown);
      document.removeEventListener("keydown", onKeyDown);
    };
  }, [open, load]);

  const markRead = async (alert: AdminAlert) => {
    if (alert.is_read || busyId) return;
    setBusyId(alert.id);
    try {
      const updated = await apiFetch<AdminAlert>(
        `/admin/alerts/${alert.id}/read`,
        { method: "POST" },
        token
      );
      setAlerts((current) =>
        current.map((item) => (item.id === alert.id ? { ...item, ...updated } : item))
      );
      setUnread((count) => Math.max(0, count - 1));
      setError("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not mark notification read");
    } finally {
      setBusyId("");
    }
  };

  const markAllRead = async () => {
    if (busyId || unread === 0) return;
    setBusyId("all");
    try {
      const data = await apiFetch<AdminAlertListResponse>(
        "/admin/alerts/read-all",
        { method: "POST" },
        token
      );
      setAlerts(Array.isArray(data.items) ? data.items : []);
      setUnread(Number(data.unread) || 0);
      setError("");
    } catch (err) {
      setError(err instanceof Error ? err.message : "Could not mark notifications read");
    } finally {
      setBusyId("");
    }
  };

  return (
    <div ref={rootRef} className="relative">
      <button
        type="button"
        onClick={() => setOpen((value) => !value)}
        className="btn-ghost relative h-9 w-9 px-0"
        aria-label={`Notifications${unread > 0 ? ` (${unread} unread)` : ""}`}
        aria-expanded={open}
        aria-haspopup="dialog"
        title="Admin notifications"
      >
        <Bell className="h-4 w-4" />
        {unread > 0 && (
          <span className="absolute -right-1 -top-1 grid h-5 min-w-5 place-items-center rounded-full bg-danger px-1 text-[10px] font-bold leading-none text-white">
            {unread > 99 ? "99+" : unread}
          </span>
        )}
      </button>

      {open && (
        <div
          role="dialog"
          aria-label="Admin notifications"
          className="absolute right-0 top-full z-50 mt-2 w-[min(24rem,calc(100vw-2rem))] overflow-hidden rounded-2xl border border-line bg-surface shadow-float animate-fade-in"
        >
          <div className="flex items-center justify-between gap-2 border-b border-line px-4 py-3">
            <div className="min-w-0">
              <p className="text-sm font-semibold text-ink">Notifications</p>
              <p className="text-xs text-muted">
                {unread > 0
                  ? `${unread} unread failure${unread === 1 ? "" : "s"}`
                  : "No unread failures"}
              </p>
            </div>
            <div className="flex shrink-0 items-center gap-1">
              {unread > 0 && (
                <button
                  type="button"
                  onClick={() => void markAllRead()}
                  disabled={busyId === "all"}
                  className="btn-ghost h-8 gap-1 px-2 text-xs"
                >
                  <CheckCheck className="h-3.5 w-3.5" />
                  Mark all read
                </button>
              )}
              <button
                type="button"
                onClick={() => void load()}
                disabled={loading}
                className="btn-ghost h-8 w-8 px-0"
                aria-label="Refresh notifications"
                title="Refresh notifications"
              >
                <RefreshCw className={classNames("h-3.5 w-3.5", loading && "animate-spin")} />
              </button>
            </div>
          </div>

          {error && (
            <p className="border-b border-danger/20 bg-danger-soft px-4 py-2 text-xs text-danger-fg">
              {error}
            </p>
          )}

          <div className="max-h-[24rem] overflow-y-auto thin-scrollbar">
            {alerts.length === 0 ? (
              <div className="flex flex-col items-center px-6 py-10 text-center">
                <CheckCircle2 className="mb-2 h-6 w-6 text-success-fg" />
                <p className="text-sm font-medium text-ink">All clear</p>
                <p className="mt-1 text-xs leading-5 text-muted">
                  SMS, push, Guard, AI, sync, autopilot, and app-uninstall notices
                  will appear here automatically.
                </p>
              </div>
            ) : (
              <ul className="divide-y divide-line">
                {alerts.map((alert) => {
                  const Icon =
                    alert.severity === "warning"
                      ? AlertTriangle
                      : alert.severity === "error"
                        ? AlertTriangle
                        : Info;
                  const tone =
                    alert.severity === "error"
                      ? "text-danger-fg"
                      : alert.severity === "warning"
                        ? "text-warning-fg"
                        : "text-info-fg";
                  const deviceId =
                    typeof alert.details?.device_id === "string"
                      ? (alert.details.device_id as string)
                      : alert.resource_type === "guard_device" && alert.resource_id
                        ? alert.resource_id
                        : undefined;
                  const contactEmail =
                    typeof alert.details?.user_email === "string"
                      ? alert.details.user_email.trim()
                      : "";
                  const contactPhone =
                    typeof alert.details?.user_phone === "string"
                      ? alert.details.user_phone.trim()
                      : "";
                  const emailHref = /^[^\s@]+@[^\s@]+\.[^\s@]+$/.test(contactEmail)
                    ? `mailto:${contactEmail}?subject=${encodeURIComponent(
                        "Guardian AI app removal feedback"
                      )}`
                    : "";
                  const phoneDigits = contactPhone.replace(/[^\d+]/g, "");
                  const phoneHref = phoneDigits ? `tel:${phoneDigits}` : "";
                  return (
                    <li
                      key={alert.id}
                      className={classNames("px-4 py-3", !alert.is_read && "bg-subtle")}
                    >
                      <div className="flex items-start gap-3">
                        <span
                          className={classNames(
                            "mt-0.5 grid h-7 w-7 shrink-0 place-items-center rounded-lg border border-line bg-surface",
                            tone
                          )}
                        >
                          <Icon className="h-3.5 w-3.5" />
                        </span>
                        <div className="min-w-0 flex-1">
                          <div className="flex items-start justify-between gap-2">
                            <p
                              className={classNames(
                                "text-sm leading-5",
                                alert.is_read ? "font-medium text-muted" : "font-semibold text-ink"
                              )}
                            >
                              {alert.title}
                            </p>
                            {!alert.is_read && (
                              <span className="mt-1.5 h-2 w-2 shrink-0 rounded-full bg-danger" />
                            )}
                          </div>
                          <p className="mt-0.5 break-words text-xs leading-5 text-muted">
                            {alert.message}
                          </p>
                          <div className="mt-1.5 flex flex-wrap items-center gap-2 text-[11px] text-muted">
                            <span title={formatDateTime(alert.created_at)}>
                              {relativeTime(alert.created_at)}
                            </span>
                            <span className="rounded-full border border-line bg-surface px-1.5 py-0.5 uppercase tracking-wide">
                              {alert.category}
                            </span>
                            {deviceId && onOpenGuard && (
                              <button
                                type="button"
                                onClick={() => {
                                  setOpen(false);
                                  onOpenGuard(deviceId);
                                }}
                                className="font-medium text-brand-strong underline-offset-2 hover:underline"
                              >
                                Open device
                              </button>
                            )}
                            {emailHref && (
                              <a
                                href={emailHref}
                                onClick={() => setOpen(false)}
                                className="font-medium text-brand-strong underline-offset-2 hover:underline"
                                title={`Email ${contactEmail}`}
                              >
                                Email user
                              </a>
                            )}
                            {phoneHref && (
                              <a
                                href={phoneHref}
                                onClick={() => setOpen(false)}
                                className="font-medium text-brand-strong underline-offset-2 hover:underline"
                                title={`Call ${contactPhone}`}
                              >
                                Call user
                              </a>
                            )}
                            {!alert.is_read && (
                              <button
                                type="button"
                                onClick={() => void markRead(alert)}
                                disabled={busyId === alert.id}
                                className="font-medium text-brand-strong underline-offset-2 hover:underline disabled:opacity-60"
                              >
                                {busyId === alert.id ? "Marking…" : "Mark read"}
                              </button>
                            )}
                          </div>
                        </div>
                      </div>
                    </li>
                  );
                })}
              </ul>
            )}
          </div>
        </div>
      )}
    </div>
  );
}
