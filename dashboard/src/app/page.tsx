"use client";

import React, { useCallback, useEffect, useMemo, useRef, useState } from "react";
import { Moon, RefreshCw, Shield, Sun } from "lucide-react";
import {
  apiFetch,
  REFRESH_STORAGE_KEY,
  TOKEN_STORAGE_KEY,
  type AdminGuardDevice,
  type AdminGuardEvent,
  type AdminIncident,
  type AdminNotificationRow,
  type AdminUser,
  type AIMonitoring,
  type AppConfigValues,
  type AppRelease,
  type AuditLogEntry,
  type AuthTokenResponse,
  type AutopilotStatus,
  type CaseFileListItem,
  type DashboardResponse,
  type GdIntakeResponse,
  type GuardCommand,
  type GuardCommandCreateResponse,
  type KnowledgeDoc,
  type LiveMapResponse,
  type UsageOverview,
} from "@/lib/api";
import {
  buildCriticalItems,
  type CommandName,
  type CriticalItem,
} from "@/lib/admin-ui";
import { canAccessDashboard, canAccessTab, isAdminRole, type TabId } from "@/lib/navigation";
import AdminShell from "@/components/admin/AdminShell";
import CommandDialog, { type CommandSubmit } from "@/components/admin/CommandDialog";
import CommandPalette from "@/components/admin/CommandPalette";
import LockdownAlertDialog from "@/components/admin/LockdownAlertDialog";
import OperationsHome from "@/components/admin/OperationsHome";
import IncidentsWorkspace from "@/components/admin/IncidentsWorkspace";
import GuardWorkspace from "@/components/admin/GuardWorkspace";
import MapWorkspace from "@/components/admin/MapWorkspace";
import type { MapFocusRequest } from "@/components/LiveGuardMap";
import CaseFilesWorkspace from "@/components/admin/CaseFilesWorkspace";
import GdIntakeWorkspace from "@/components/admin/GdIntakeWorkspace";
import LogsWorkspace from "@/components/admin/LogsWorkspace";
import AutomationWorkspace from "@/components/admin/AutomationWorkspace";
import UsersWorkspace from "@/components/admin/UsersWorkspace";
import AppControlWorkspace from "@/components/admin/AppControlWorkspace";
import KnowledgeWorkspace from "@/components/admin/KnowledgeWorkspace";
import MonitoringWorkspace from "@/components/admin/MonitoringWorkspace";
import AiPipelineWorkspace from "@/components/admin/AiPipelineWorkspace";
import AuditWorkspace from "@/components/admin/AuditWorkspace";
import { Spinner, ToastStack, type ToastMessage } from "@/components/admin/ui";

export const dynamic = "force-dynamic";

const EMPTY_INTAKE: GdIntakeResponse = { submissions: [], links: [] };

export default function AdminDashboardPage() {
  const [token, setToken] = useState("");
  const [role, setRole] = useState("");
  const [displayName, setDisplayName] = useState("");
  const [accountEmail, setAccountEmail] = useState("");
  const [email, setEmail] = useState("admin@guardianai.app");
  const [password, setPassword] = useState("");
  const [authError, setAuthError] = useState("");
  const [authBusy, setAuthBusy] = useState(false);
  const [theme, setTheme] = useState<"light" | "dark">("light");
  const [tab, setTab] = useState<TabId>("operations");
  const [loading, setLoading] = useState(false);
  const [error, setError] = useState("");
  const [refreshWarning, setRefreshWarning] = useState("");
  const [connectionError, setConnectionError] = useState("");
  const [lastUpdated, setLastUpdated] = useState<Date | null>(null);
  const [paletteOpen, setPaletteOpen] = useState(false);
  const [lockdownAlertOpen, setLockdownAlertOpen] = useState(false);
  const [lockdownAlertKey, setLockdownAlertKey] = useState("");
  const [commandOpen, setCommandOpen] = useState(false);
  const [commandDeviceId, setCommandDeviceId] = useState("");
  const [commandName, setCommandName] = useState<CommandName>("request_checkin");
  const [mapFocusRequest, setMapFocusRequest] = useState<MapFocusRequest | null>(null);
  const [toasts, setToasts] = useState<ToastMessage[]>([]);

  const [dashboard, setDashboard] = useState<DashboardResponse | null>(null);
  const [incidents, setIncidents] = useState<AdminIncident[]>([]);
  const [users, setUsers] = useState<AdminUser[]>([]);
  const [knowledge, setKnowledge] = useState<KnowledgeDoc[]>([]);
  const [monitoring, setMonitoring] = useState<AIMonitoring | null>(null);
  const [auditLogs, setAuditLogs] = useState<AuditLogEntry[]>([]);
  const [guardDevices, setGuardDevices] = useState<AdminGuardDevice[]>([]);
  const [guardEvents, setGuardEvents] = useState<AdminGuardEvent[]>([]);
  const [liveMap, setLiveMap] = useState<LiveMapResponse | null>(null);
  const [commands, setCommands] = useState<GuardCommand[]>([]);
  const [caseFiles, setCaseFiles] = useState<CaseFileListItem[]>([]);
  const [appReleases, setAppReleases] = useState<AppRelease[]>([]);
  const [appConfig, setAppConfig] = useState<AppConfigValues | null>(null);
  const [appUsage, setAppUsage] = useState<UsageOverview | null>(null);
  const [sentNotifications, setSentNotifications] = useState<AdminNotificationRow[]>([]);
  const [gdIntake, setGdIntake] = useState<GdIntakeResponse>(EMPTY_INTAKE);
  const [gdLoading, setGdLoading] = useState(false);
  const [gdError, setGdError] = useState("");
  const [autopilotStatus, setAutopilotStatus] = useState<AutopilotStatus | null>(null);

  const [selectedIncidentId, setSelectedIncidentId] = useState<string | null>(null);
  const [selectedDeviceId, setSelectedDeviceId] = useState<string | null>(null);
  const [caseFileRequestId, setCaseFileRequestId] = useState<string | null>(null);

  const visitLogged = useRef(false);
  const authBusyRef = useRef(false);
  const fullSeqRef = useRef(0);
  const pollInFlightRef = useRef(false);
  const pollFailuresRef = useRef(0);
  const overlayOpenRef = useRef(false);
  overlayOpenRef.current = paletteOpen || commandOpen;
  const previousCriticalKeysRef = useRef<Set<string>>(new Set());
  const pendingAlertKeyRef = useRef<string | null>(null);
  const devAutoLogin =
    process.env.NODE_ENV === "development" &&
    process.env.NEXT_PUBLIC_DEV_AUTO_LOGIN === "true";
  const [autoLoginPending, setAutoLoginPending] = useState(devAutoLogin);

  const isAdmin = isAdminRole(role);
  const criticalItems = useMemo<CriticalItem[]>(
    () =>
      buildCriticalItems(
        liveMap?.emergencies ?? [],
        guardDevices,
        liveMap?.shutdown_alerts ?? []
      ),
    [liveMap, guardDevices]
  );

  const pushToast = useCallback(
    (tone: ToastMessage["tone"], title: string, message?: string) => {
      const id = `${Date.now()}-${Math.random().toString(36).slice(2, 8)}`;
      setToasts((current) => [...current.slice(-3), { id, tone, title, message }]);
      window.setTimeout(() => {
        setToasts((current) => current.filter((toast) => toast.id !== id));
      }, 6000);
    },
    []
  );

  useEffect(() => {
    const saved = window.localStorage.getItem("guardian-theme");
    const initial = saved === "dark" ? "dark" : "light";
    setTheme(initial);
    document.documentElement.classList.toggle("dark", initial === "dark");
  }, []);

  const toggleTheme = () => {
    setTheme((current) => {
      const next = current === "light" ? "dark" : "light";
      document.documentElement.classList.toggle("dark", next === "dark");
      window.localStorage.setItem("guardian-theme", next);
      return next;
    });
  };

  useEffect(() => {
    const onKeyDown = (event: KeyboardEvent) => {
      if ((event.metaKey || event.ctrlKey) && event.key.toLowerCase() === "k") {
        event.preventDefault();
        setPaletteOpen((current) => !current);
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, []);

  const applyAuth = useCallback((response: AuthTokenResponse) => {
    if (!canAccessDashboard(response.role)) {
      setAuthError("Access denied: operator, reviewer, or administrator role is required.");
      return false;
    }
    window.sessionStorage.setItem(TOKEN_STORAGE_KEY, response.access_token);
    window.sessionStorage.setItem(REFRESH_STORAGE_KEY, response.refresh_token);
    window.sessionStorage.setItem("guardian_admin_role", response.role);
    if (response.full_name) window.sessionStorage.setItem("guardian_admin_name", response.full_name);
    if (response.email) window.sessionStorage.setItem("guardian_admin_email", response.email);
    setRole(response.role);
    setDisplayName(response.full_name || window.sessionStorage.getItem("guardian_admin_name") || "");
    setAccountEmail(response.email || window.sessionStorage.getItem("guardian_admin_email") || "");
    setToken(response.access_token);
    setAuthError("");
    return true;
  }, []);

  const endSession = useCallback((reason = "") => {
    fullSeqRef.current += 1;
    pollInFlightRef.current = false;
    pollFailuresRef.current = 0;
    window.sessionStorage.removeItem(TOKEN_STORAGE_KEY);
    window.sessionStorage.removeItem(REFRESH_STORAGE_KEY);
    window.sessionStorage.removeItem("guardian_admin_role");
    window.sessionStorage.removeItem("guardian_admin_name");
    window.sessionStorage.removeItem("guardian_admin_email");
    previousCriticalKeysRef.current = new Set();
    pendingAlertKeyRef.current = null;
    setToken("");
    setRole("");
    setDisplayName("");
    setAccountEmail("");
    setPassword("");
    setAuthBusy(false);
    setAuthError(reason);
    setLoading(false);
    setError("");
    setRefreshWarning("");
    setConnectionError("");
    setTab("operations");
    setDashboard(null);
    setIncidents([]);
    setUsers([]);
    setKnowledge([]);
    setMonitoring(null);
    setAuditLogs([]);
    setGuardDevices([]);
    setGuardEvents([]);
    setLiveMap(null);
    setCommands([]);
    setCaseFiles([]);
    setAppReleases([]);
    setAppConfig(null);
    setAppUsage(null);
    setSentNotifications([]);
    setGdIntake(EMPTY_INTAKE);
    setGdLoading(false);
    setGdError("");
    setAutopilotStatus(null);
    setSelectedIncidentId(null);
    setSelectedDeviceId(null);
    setCaseFileRequestId(null);
    setLockdownAlertOpen(false);
    setLockdownAlertKey("");
    setMapFocusRequest(null);
    setCommandOpen(false);
    setPaletteOpen(false);
    setToasts([]);
    visitLogged.current = false;
  }, []);

  useEffect(() => {
    const onSessionExpired = () => endSession("Session expired. Sign in again.");
    window.addEventListener("guardian:session-expired", onSessionExpired);
    return () => window.removeEventListener("guardian:session-expired", onSessionExpired);
  }, [endSession]);

  useEffect(() => {
    const savedRole = window.sessionStorage.getItem("guardian_admin_role") || "";
    const savedName = window.sessionStorage.getItem("guardian_admin_name") || "";
    const savedEmail = window.sessionStorage.getItem("guardian_admin_email") || "";
    if (savedRole) setRole(savedRole);
    if (savedName) setDisplayName(savedName);
    if (savedEmail) setAccountEmail(savedEmail);
    const savedToken = window.sessionStorage.getItem(TOKEN_STORAGE_KEY);
    if (savedToken) {
      setToken(savedToken);
      setAutoLoginPending(false);
      return;
    }
    if (!devAutoLogin) {
      setAutoLoginPending(false);
      return;
    }
    let cancelled = false;
    (async () => {
      try {
        const response = await apiFetch<AuthTokenResponse>("/auth/login", {
          method: "POST",
          body: JSON.stringify({
            email: process.env.NEXT_PUBLIC_DEV_ADMIN_EMAIL || "admin@guardianai.app",
            password: process.env.NEXT_PUBLIC_DEV_ADMIN_PASSWORD || "",
          }),
        });
        if (!cancelled) applyAuth(response);
      } catch (err) {
        if (!cancelled) setAuthError(err instanceof Error ? err.message : "Development auto-login failed");
      } finally {
        if (!cancelled) setAutoLoginPending(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [devAutoLogin, applyAuth]);

  useEffect(() => {
    const onTokenRefreshed = (event: Event) => {
      const detail = (event as CustomEvent<AuthTokenResponse>).detail;
      if (detail?.access_token) setToken(detail.access_token);
      if (detail?.role) setRole(detail.role);
    };
    window.addEventListener("guardian:token-refreshed", onTokenRefreshed);
    return () => window.removeEventListener("guardian:token-refreshed", onTokenRefreshed);
  }, []);

  const loadAllData = useCallback(
    async (authToken: string) => {
      const seq = ++fullSeqRef.current;
      setLoading(true);
      setError("");
      setRefreshWarning("");

      type Result<T> = { ok: true; label: string; value: T } | { ok: false; label: string; message: string };
      const fetchResult = async <T,>(label: string, path: string): Promise<Result<T>> => {
        try {
          return { ok: true, label, value: await apiFetch<T>(path, {}, authToken) };
        } catch (err) {
          return { ok: false, label, message: err instanceof Error ? err.message : "Request failed" };
        }
      };

      try {
        const [dashR, incR, kbR, monR, logsR, guardR, eventsR, liveR, cmdsR, filesR] = await Promise.all([
          fetchResult<DashboardResponse>("dashboard", "/admin/dashboard"),
          fetchResult<AdminIncident[]>("incidents", "/admin/incidents"),
          fetchResult<KnowledgeDoc[]>("knowledge base", "/admin/knowledge"),
          fetchResult<AIMonitoring>("AI monitoring", "/admin/ai-monitoring"),
          fetchResult<AuditLogEntry[]>("audit log", "/admin/audit-logs"),
          fetchResult<AdminGuardDevice[]>("Guard devices", "/admin/guard/devices"),
          fetchResult<AdminGuardEvent[]>("Guard events", "/admin/guard/events?limit=100"),
          fetchResult<LiveMapResponse>("live map", "/admin/guard/live-map"),
          fetchResult<GuardCommand[]>("command queue", "/admin/guard/commands?limit=50"),
          fetchResult<CaseFileListItem[]>("case files", "/admin/case-files?limit=200"),
        ]);
        if (seq !== fullSeqRef.current) return;

        const failures: Array<{ label: string; message: string }> = [];
        const track = <T,>(result: Result<T>) => {
          if (!result.ok) failures.push({ label: result.label, message: result.message });
        };

        if (dashR.ok) setDashboard(dashR.value); else track(dashR);
        if (incR.ok) setIncidents(incR.value); else track(incR);
        if (kbR.ok) setKnowledge(kbR.value); else track(kbR);
        if (monR.ok) setMonitoring(monR.value); else track(monR);
        if (logsR.ok) setAuditLogs(logsR.value); else track(logsR);
        if (guardR.ok) {
          const guard = guardR.value;
          setGuardDevices(guard);
          setSelectedDeviceId((current) =>
            current && guard.some((device) => device.id === current) ? current : guard[0]?.id ?? null
          );
        } else {
          track(guardR);
        }
        if (eventsR.ok) setGuardEvents(eventsR.value); else track(eventsR);
        if (liveR.ok) setLiveMap(liveR.value); else track(liveR);
        if (cmdsR.ok) setCommands(cmdsR.value); else track(cmdsR);
        if (filesR.ok) setCaseFiles(filesR.value); else track(filesR);
        setLastUpdated(new Date());

        const adminFailures: Array<{ label: string; message: string }> = [];
        if (isAdminRole(role)) {
          const [usersR, releasesR, configR, usageR, notifyR, autopilotR] = await Promise.all([
            fetchResult<AdminUser[]>("users", "/admin/users"),
            fetchResult<AppRelease[]>("app releases", "/admin/app/releases"),
            fetchResult<{ values: AppConfigValues }>("app config", "/admin/app/config"),
            fetchResult<UsageOverview>("usage", "/admin/usage/overview?days=7"),
            fetchResult<AdminNotificationRow[]>("notification history", "/admin/notifications?limit=50"),
            fetchResult<AutopilotStatus>("autopilot status", "/admin/autopilot/status"),
          ]);
          if (seq !== fullSeqRef.current) return;
          const trackAdmin = <T,>(result: Result<T>) => {
            if (!result.ok) adminFailures.push({ label: result.label, message: result.message });
          };
          if (usersR.ok) setUsers(usersR.value); else trackAdmin(usersR);
          if (releasesR.ok) setAppReleases(releasesR.value); else trackAdmin(releasesR);
          if (configR.ok) setAppConfig(configR.value.values); else trackAdmin(configR);
          if (usageR.ok) setAppUsage(usageR.value); else trackAdmin(usageR);
          if (notifyR.ok) setSentNotifications(notifyR.value); else trackAdmin(notifyR);
          if (autopilotR.ok) setAutopilotStatus(autopilotR.value); else trackAdmin(autopilotR);
        } else {
          setUsers([]);
        }

        const allFailures = [...failures, ...adminFailures];
        const coreFailed = [dashR, incR, guardR, liveR].every((result) => !result.ok);
        if (coreFailed) {
          setError("Could not load operational data. Check connectivity and sign in.");
        } else if (allFailures.length > 0) {
          setRefreshWarning(
            `Some live data could not be refreshed: ${allFailures
              .slice(0, 4)
              .map((failure) => failure.label)
              .join(", ")}. Existing data was kept.`
          );
        } else {
          pollFailuresRef.current = 0;
          setConnectionError("");
        }
      } catch (err) {
        if (seq === fullSeqRef.current) {
          setError(err instanceof Error ? err.message : "Failed to load backend data");
        }
      } finally {
        if (seq === fullSeqRef.current) setLoading(false);
      }
    },
    [role]
  );

  useEffect(() => {
    if (!token) return;
    void loadAllData(token);
  }, [token, loadAllData]);

  useEffect(() => {
    if (!token) {
      visitLogged.current = false;
      return;
    }
    if (visitLogged.current) return;
    visitLogged.current = true;
    void apiFetch<{ recorded: boolean }>("/admin/visit?view=dashboard", { method: "POST" }, token).catch(() => {
      visitLogged.current = false;
    });
  }, [token]);

  const pollCore = useCallback(
    async (authToken: string) => {
      if (!authToken || document.hidden || overlayOpenRef.current || pollInFlightRef.current) return;
      pollInFlightRef.current = true;
      const seqAtStart = fullSeqRef.current;
      try {
        const [live, guard, inc, files, cmds] = await Promise.all([
          apiFetch<LiveMapResponse>("/admin/guard/live-map", {}, authToken),
          apiFetch<AdminGuardDevice[]>("/admin/guard/devices", {}, authToken),
          apiFetch<AdminIncident[]>("/admin/incidents", {}, authToken),
          apiFetch<CaseFileListItem[]>("/admin/case-files?limit=200", {}, authToken),
          apiFetch<GuardCommand[]>("/admin/guard/commands?limit=50", {}, authToken),
        ]);
        if (seqAtStart !== fullSeqRef.current) return;
        setLiveMap(live);
        setGuardDevices(guard);
        setIncidents(inc);
        setCaseFiles(files);
        setCommands(cmds);
        setSelectedDeviceId((current) =>
          current && guard.some((device) => device.id === current) ? current : guard[0]?.id ?? null
        );
        setLastUpdated(new Date());
        pollFailuresRef.current = 0;
        setConnectionError("");

        if (isAdminRole(role)) {
          try {
            const autopilot = await apiFetch<AutopilotStatus>("/admin/autopilot/status", {}, authToken);
            if (seqAtStart === fullSeqRef.current) setAutopilotStatus(autopilot);
          } catch {
            // Autopilot status is optional; core polling still succeeded.
          }
        }
      } catch {
        if (seqAtStart !== fullSeqRef.current) return;
        pollFailuresRef.current += 1;
        if (pollFailuresRef.current >= 2) {
          setConnectionError("Live updates are delayed. Showing the last confirmed data.");
        }
      } finally {
        pollInFlightRef.current = false;
      }
    },
    [role]
  );

  useEffect(() => {
    if (!token) return;
    const interval = window.setInterval(() => void pollCore(token), 12000);
    return () => window.clearInterval(interval);
  }, [token, pollCore]);

  const refreshGdIntake = useCallback(async (authToken: string) => {
    if (!authToken) return;
    const isCurrent = () => window.sessionStorage.getItem(TOKEN_STORAGE_KEY) === authToken;
    setGdLoading(true);
    setGdError("");
    try {
      const data = await apiFetch<GdIntakeResponse>("/admin/gd-intake?limit=100", {}, authToken);
      if (isCurrent()) setGdIntake(data);
    } catch (err) {
      if (isCurrent()) setGdError(err instanceof Error ? err.message : "Failed to load GD intake");
    } finally {
      if (isCurrent()) setGdLoading(false);
    }
  }, []);

  useEffect(() => {
    if (token && tab === "gdintake") void refreshGdIntake(token);
  }, [token, tab, refreshGdIntake]);

  useEffect(() => {
    if (!token) {
      previousCriticalKeysRef.current = new Set();
      return;
    }
    const currentKeys = new Set(criticalItems.map((item) => item.key));
    const newItems = criticalItems.filter((item) => !previousCriticalKeysRef.current.has(item.key));
    previousCriticalKeysRef.current = currentKeys;
    if (newItems.length === 0) return;
    const target = newItems[0];
    if (commandOpen || paletteOpen) {
      pendingAlertKeyRef.current = target.key;
      return;
    }
    if (lockdownAlertOpen) {
      pushToast(
        "danger",
        "Another security alert triggered",
        `${target.deviceLabel} — ${target.kind === "lockdown" ? "lockdown is active" : target.kind === "shutdown" ? "device was switched off while Guard was on" : target.title}.`
      );
      return;
    }
    setLockdownAlertKey(target.key);
    setLockdownAlertOpen(true);
  }, [token, criticalItems, commandOpen, paletteOpen, lockdownAlertOpen, pushToast]);

  useEffect(() => {
    const pending = pendingAlertKeyRef.current;
    if (!pending || commandOpen || paletteOpen) return;
    pendingAlertKeyRef.current = null;
    const target = criticalItems.find((item) => item.key === pending);
    if (!target) return;
    if (lockdownAlertOpen) {
      pushToast(
        "danger",
        "Another security alert triggered",
        `${target.deviceLabel} — ${target.kind === "lockdown" ? "lockdown is active" : target.kind === "shutdown" ? "device was switched off while Guard was on" : target.title}.`
      );
      return;
    }
    setLockdownAlertKey(pending);
    setLockdownAlertOpen(true);
  }, [commandOpen, paletteOpen, lockdownAlertOpen, criticalItems, pushToast]);

  useEffect(() => {
    if (!token || !role) return;
    if (!canAccessTab(tab, role)) setTab("operations");
  }, [token, role, tab]);

  useEffect(() => {
    window.scrollTo(0, 0);
  }, [tab]);

  const refreshAll = useCallback(async () => {
    if (!token) return;
    await loadAllData(token);
  }, [token, loadAllData]);

  useEffect(() => {
    if (!token) return;
    const onVisible = () => {
      if (!document.hidden) void refreshAll();
    };
    document.addEventListener("visibilitychange", onVisible);
    return () => document.removeEventListener("visibilitychange", onVisible);
  }, [token, refreshAll]);

  const handleLogin = async (event: React.FormEvent) => {
    event.preventDefault();
    if (authBusyRef.current) return;
    authBusyRef.current = true;
    setAuthBusy(true);
    setAuthError("");
    try {
      const response = await apiFetch<AuthTokenResponse>("/auth/login", {
        method: "POST",
        body: JSON.stringify({ email, password }),
      });
      if (applyAuth(response)) setPassword("");
    } catch (err) {
      setAuthError(err instanceof Error ? err.message : "Authentication failed");
    } finally {
      authBusyRef.current = false;
      setAuthBusy(false);
    }
  };

  const handleLogout = () => endSession();

  const navigate = useCallback(
    (nextTab: TabId) => {
      if (!canAccessTab(nextTab, role)) {
        pushToast("warning", "Administrator access required");
        return;
      }
      setTab(nextTab);
    },
    [role, pushToast]
  );

  const openIncidentById = useCallback((incidentId: string) => {
    setSelectedIncidentId(incidentId);
    setTab("incidents");
  }, []);

  const openIncident = useCallback((incident: AdminIncident) => {
    setSelectedIncidentId(incident.id);
    setTab("incidents");
  }, []);

  const openCaseFile = useCallback((incidentId: string) => {
    setCaseFileRequestId(incidentId);
    setTab("casefiles");
  }, []);

  const openGuard = useCallback((deviceId: string) => {
    setSelectedDeviceId(deviceId);
    setTab("guard");
  }, []);

  const focusMapDevice = useCallback((deviceId: string) => {
    setMapFocusRequest((current) => ({
      deviceId,
      nonce: (current?.nonce ?? 0) + 1,
    }));
  }, []);

  const openMap = useCallback(
    (deviceId?: string) => {
      if (deviceId) focusMapDevice(deviceId);
      setTab("map");
    },
    [focusMapDevice]
  );

  const openAlert = useCallback(
    (key?: string) => {
      if (!key && criticalItems.length === 0) {
        pushToast("success", "No active emergencies", "Guard is quiet right now.");
        return;
      }
      setLockdownAlertKey(key ?? "");
      setLockdownAlertOpen(true);
    },
    [criticalItems.length, pushToast]
  );

  const openCommand = useCallback((deviceId: string, command: CommandName) => {
    setCommandDeviceId(deviceId);
    setCommandName(command);
    setCommandOpen(true);
  }, []);

  const queueCommand = useCallback(
    async (payload: CommandSubmit) => {
      const response = await apiFetch<GuardCommandCreateResponse>(
        "/admin/guard/commands",
        {
          method: "POST",
          body: JSON.stringify({
            device_id: payload.deviceId,
            command: payload.command,
            reason: payload.reason,
            expires_in_minutes: payload.expiryMinutes,
          }),
        },
        token
      );
      pushToast("success", "Command queued", response.note || "The device receives it on the next telemetry sync.");
      try {
        setCommands(await apiFetch<GuardCommand[]>("/admin/guard/commands?limit=50", {}, token));
      } catch {
        // The poll will reconcile the queue; the command itself was already accepted.
      }
    },
    [token, pushToast]
  );

  const cancelCommand = useCallback(
    async (commandId: string) => {
      await apiFetch(`/admin/guard/commands/${commandId}/cancel`, { method: "POST" }, token);
      setCommands(await apiFetch<GuardCommand[]>("/admin/guard/commands?limit=50", {}, token));
    },
    [token]
  );

  const deleteDevice = useCallback(
    async (device: AdminGuardDevice) => {
      await apiFetch(`/admin/guard/devices/${device.id}`, { method: "DELETE" }, token);
      setGuardDevices((current) => current.filter((item) => item.id !== device.id));
      setCommands((current) => current.filter((item) => item.device_id !== device.id));
      setGuardEvents((current) => current.filter((item) => item.device_id !== device.id));
      setLiveMap((current) =>
        current ? { ...current, devices: current.devices.filter((item) => item.id !== device.id) } : current
      );
      setSelectedDeviceId((current) => (current === device.id ? null : current));
      await refreshAll();
    },
    [token, refreshAll]
  );

  if (!token) {
    if (autoLoginPending) {
      return (
        <main className="flex min-h-screen items-center justify-center p-6">
          <div className="panel flex items-center gap-3 px-6 py-5 text-sm text-muted">
            <Spinner className="text-brand" />
            Opening development console…
          </div>
        </main>
      );
    }
    return (
      <main className="relative flex min-h-screen items-center justify-center overflow-hidden p-6">
        <div className="pointer-events-none absolute inset-0 bg-[radial-gradient(ellipse_70%_50%_at_50%_-10%,rgb(var(--brand)/0.16),transparent_70%)]" />
        <button
          type="button"
          onClick={toggleTheme}
          className="btn-ghost absolute right-4 top-4 h-9 w-9 px-0"
          aria-label={theme === "dark" ? "Switch to light theme" : "Switch to dark theme"}
        >
          {theme === "dark" ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
        </button>
        <div className="relative z-10 w-full max-w-md">
          <div className="mb-5 flex items-center gap-3">
            <div className="grid h-12 w-12 place-items-center rounded-2xl bg-brand text-brand-fg shadow-sm">
              <Shield className="h-6 w-6" />
            </div>
            <div>
              <p className="text-lg font-semibold tracking-tight text-ink">Guardian AI</p>
              <p className="text-sm text-muted">Operations console</p>
            </div>
          </div>
          <div className="panel p-6">
            <h1 className="text-xl font-semibold tracking-tight text-ink">Sign in</h1>
            <p className="mt-1 text-sm leading-6 text-muted">
              Reviewer and administrator access. Emergencies, Guard controls, and user data are audited.
            </p>
            <form onSubmit={handleLogin} className="mt-5 space-y-4">
              <label className="block text-sm font-medium text-ink">
                Email
                <input
                  type="email"
                  value={email}
                  onChange={(event) => setEmail(event.target.value)}
                  required
                  autoComplete="username"
                  className="field mt-1.5"
                />
              </label>
              <label className="block text-sm font-medium text-ink">
                Password
                <input
                  type="password"
                  value={password}
                  onChange={(event) => setPassword(event.target.value)}
                  required
                  autoComplete="current-password"
                  placeholder="Enter your password"
                  className="field mt-1.5"
                />
              </label>
              {authError && (
                <p role="alert" className="rounded-lg border border-danger/25 bg-danger-soft px-3 py-2 text-sm text-danger-fg">
                  {authError}
                </p>
              )}
              <button type="submit" className="btn-primary w-full py-2.5" disabled={authBusy}>
                {authBusy ? <Spinner /> : null}
                {authBusy ? "Signing in…" : "Sign in to operations"}
              </button>
            </form>
          </div>
          <p className="mt-4 text-center text-xs leading-5 text-muted">
            No demo mode. Live emergencies and device lockdowns appear immediately after sign-in.
          </p>
          <p className="mt-2 text-center text-[11px] leading-5 text-muted">
            © 2026 Guardian AI · RM Abir (ABIR), Nishat, and Shan. All rights reserved.
          </p>
        </div>
      </main>
    );
  }

  const page = (() => {
    switch (tab) {
      case "operations":
        return (
          <OperationsHome
            dashboard={dashboard}
            incidents={incidents}
            guardDevices={guardDevices}
            guardEvents={guardEvents}
            commands={commands}
            criticalItems={criticalItems}
            caseFiles={caseFiles}
            liveMap={liveMap}
            auditLogs={auditLogs}
            loading={loading}
            onNavigate={navigate}
            onOpenEmergency={() => openAlert()}
            onOpenIncident={openIncident}
            onOpenGuard={openGuard}
            onOpenCaseFile={openCaseFile}
          />
        );
      case "incidents":
        return (
          <IncidentsWorkspace
            token={token}
            incidents={incidents}
            selectedId={selectedIncidentId}
            onSelect={setSelectedIncidentId}
            onOpenCaseFile={openCaseFile}
            onRefresh={refreshAll}
            onToast={pushToast}
          />
        );
      case "guard":
        return (
          <GuardWorkspace
            devices={guardDevices}
            commands={commands}
            events={guardEvents}
            isAdmin={isAdmin}
            selectedDeviceId={selectedDeviceId}
            onSelectDevice={setSelectedDeviceId}
            onCommand={openCommand}
            onCancelCommand={cancelCommand}
            onDeleteDevice={deleteDevice}
            onOpenMap={() => openMap(selectedDeviceId ?? undefined)}
            onToast={pushToast}
          />
        );
      case "map":
        return (
          <MapWorkspace
            liveMap={liveMap}
            devices={guardDevices}
            loading={loading}
            focusRequest={mapFocusRequest}
            onFocusDevice={focusMapDevice}
            onRefresh={refreshAll}
            onOpenCaseFile={openCaseFile}
            onOpenEmergency={() => openAlert()}
            onOpenGuard={openGuard}
          />
        );
      case "casefiles":
        return (
          <CaseFilesWorkspace
            token={token}
            caseFiles={caseFiles}
            requestedIncidentId={caseFileRequestId}
            isAdmin={isAdmin}
            onRefresh={refreshAll}
            onOpenIncident={openIncidentById}
            onToast={pushToast}
          />
        );
      case "gdintake":
        return (
          <GdIntakeWorkspace
            token={token}
            data={gdIntake}
            isAdmin={isAdmin}
            loading={gdLoading}
            error={gdError}
            onRefresh={() => refreshGdIntake(token)}
            onToast={pushToast}
          />
        );
      case "logs":
        return <LogsWorkspace token={token} isAdmin={isAdmin} />;
      case "automation":
        return (
          <AutomationWorkspace
            token={token}
            status={autopilotStatus}
            isAdmin={isAdmin}
            onStatusChange={setAutopilotStatus}
            onRefresh={refreshAll}
            onToast={pushToast}
          />
        );
      case "users":
        return (
          <UsersWorkspace
            token={token}
            users={users}
            currentEmail={accountEmail}
            currentRole={role}
            onRefresh={refreshAll}
            onToast={pushToast}
          />
        );
      case "appcontrol":
        return (
          <AppControlWorkspace
            token={token}
            releases={appReleases}
            config={appConfig}
            usage={appUsage}
            notifications={sentNotifications}
            users={users}
            devices={guardDevices}
            onRefresh={refreshAll}
            onToast={pushToast}
          />
        );
      case "knowledge":
        return <KnowledgeWorkspace token={token} docs={knowledge} isAdmin={isAdmin} onRefresh={refreshAll} onToast={pushToast} />;
      case "monitoring":
        return <MonitoringWorkspace token={token} monitoring={monitoring} onRefresh={refreshAll} onToast={pushToast} />;
      case "aipipeline":
        return (
          <AiPipelineWorkspace
            monitoring={monitoring}
            autopilotStatus={autopilotStatus}
            knowledge={knowledge}
            onRefresh={refreshAll}
            onNavigate={navigate}
          />
        );
      case "audit":
        return <AuditWorkspace auditLogs={auditLogs} />;
      default:
        return null;
    }
  })();

  return (
    <>
      <AdminShell
        token={token}
        role={role}
        name={displayName}
        email={accountEmail || email}
        tab={tab}
        onNavigate={navigate}
        onOpenEmergency={() => openAlert()}
        criticalItems={criticalItems}
        alertRefreshSignal={lastUpdated?.getTime() ?? 0}
        onOpenGuard={openGuard}
        theme={theme}
        onToggleTheme={toggleTheme}
        onRefresh={() => void refreshAll()}
        loading={loading}
        connected={Boolean(liveMap) && !connectionError}
        lastUpdated={lastUpdated ? lastUpdated.toLocaleTimeString() : undefined}
        onOpenPalette={() => setPaletteOpen(true)}
        onLogout={handleLogout}
        autopilotArmed={autopilotStatus?.armed}
      >
        {connectionError && !error && (
          <div className="mb-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-warning/25 bg-warning-soft px-4 py-3">
            <p className="text-sm text-warning-fg">{connectionError}</p>
            <button type="button" className="btn-ghost border border-warning/25 bg-surface/70" onClick={() => void refreshAll()}>
              <RefreshCw className="h-4 w-4" />
              Retry now
            </button>
          </div>
        )}
        {refreshWarning && (
          <div className="mb-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-warning/25 bg-warning-soft px-4 py-3">
            <p className="text-sm text-warning-fg">{refreshWarning}</p>
            <button type="button" className="btn-ghost border border-warning/25 bg-surface/70" onClick={() => void refreshAll()}>
              <RefreshCw className="h-4 w-4" />
              Retry refresh
            </button>
          </div>
        )}
        {error && (
          <div className="mb-4 flex flex-wrap items-center justify-between gap-3 rounded-xl border border-danger/25 bg-danger-soft px-4 py-3">
            <p className="text-sm text-danger-fg">{error}</p>
            <button type="button" className="btn-danger-soft bg-surface/70" onClick={() => void refreshAll()}>
              <RefreshCw className="h-4 w-4" />
              Retry
            </button>
          </div>
        )}
        {page}
      </AdminShell>

      <LockdownAlertDialog
        open={lockdownAlertOpen}
        initialKey={lockdownAlertKey}
        onClose={() => setLockdownAlertOpen(false)}
        items={criticalItems}
        liveMap={liveMap}
        token={token}
        isAdmin={isAdmin}
        pollMinutes={appConfig?.command_poll_minutes}
        onOpenCaseFile={openCaseFile}
        onOpenIncident={openIncidentById}
        onOpenGuard={openGuard}
        onOpenMap={(deviceId) => openMap(deviceId)}
        onSendCommand={(deviceId, command) => openCommand(deviceId, command)}
      />

      <CommandDialog
        open={commandOpen}
        onClose={() => setCommandOpen(false)}
        devices={guardDevices}
        isAdmin={isAdmin}
        pollMinutes={appConfig?.command_poll_minutes}
        initialDeviceId={commandDeviceId}
        initialCommand={commandName}
        onQueue={queueCommand}
      />

      <CommandPalette
        open={paletteOpen}
        onClose={() => setPaletteOpen(false)}
        role={role}
        incidents={incidents}
        devices={guardDevices}
        users={users}
        caseFiles={caseFiles}
        criticalCount={criticalItems.length}
        onNavigate={navigate}
        onOpenEmergency={() => openAlert()}
        onOpenIncident={openIncidentById}
        onOpenCaseFile={openCaseFile}
        onOpenGuard={openGuard}
        onRefresh={() => void refreshAll()}
      />

      <ToastStack toasts={toasts} onDismiss={(id) => setToasts((current) => current.filter((toast) => toast.id !== id))} />
    </>
  );
}
