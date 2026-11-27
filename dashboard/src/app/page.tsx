"use client";

import React, { useCallback, useEffect, useState } from "react";
import {
  Activity,
  BookOpen,
  CheckCircle2,
  Cpu,
  Download,
  FileText,
  FileWarning,
  Lock,
  LogOut,
  Map,
  RefreshCw,
  Send,
  Shield,
  Smartphone,
  Users,
  X,
} from "lucide-react";
import {
  AdminGuardDevice,
  AdminGuardEvent,
  AdminIncident,
  AdminUser,
  AIMonitoring,
  apiFetch,
  AuditLogEntry,
  CaseFileDetail,
  CaseFileListItem,
  DashboardResponse,
  GuardCommand,
  GuardCommandCreateResponse,
  KnowledgeDoc,
  LiveMapResponse,
} from "@/lib/api";
import LiveGuardMap from "@/components/LiveGuardMap";
import { downloadCaseFilePdf } from "@/lib/pdf";

export const dynamic = "force-dynamic";

type TabId =
  | "overview"
  | "incidents"
  | "guard"
  | "live"
  | "casefiles"
  | "users"
  | "knowledge"
  | "monitoring"
  | "audit";

type CaseFilePayload = {
  occurred_at?: string;
  location?: string;
  location_accuracy_meters?: number | null;
  coordinates_available?: boolean;
  device_description?: string;
  imei_masked?: string;
  narrative?: string;
  actions_completed?: string[];
  timeline_count?: number;
};

export default function AdminDashboardPage() {
  const [token, setToken] = useState<string>("");
  const [email, setEmail] = useState<string>("admin@guardianai.app");
  const [password, setPassword] = useState<string>("");
  const [authError, setAuthError] = useState<string>("");
  const [tab, setTab] = useState<TabId>("overview");
  const [loading, setLoading] = useState<boolean>(false);
  const [error, setError] = useState<string>("");
  const devAutoLogin =
    process.env.NODE_ENV === "development" &&
    process.env.NEXT_PUBLIC_DEV_AUTO_LOGIN === "true";
  const [autoLoginPending, setAutoLoginPending] = useState<boolean>(devAutoLogin);

  const [dashboard, setDashboard] = useState<DashboardResponse | null>(null);
  const [incidents, setIncidents] = useState<AdminIncident[]>([]);
  const [users, setUsers] = useState<AdminUser[]>([]);
  const [knowledge, setKnowledge] = useState<KnowledgeDoc[]>([]);
  const [monitoring, setMonitoring] = useState<AIMonitoring | null>(null);
  const [auditLogs, setAuditLogs] = useState<AuditLogEntry[]>([]);
  const [guardDevices, setGuardDevices] = useState<AdminGuardDevice[]>([]);
  const [guardEvents, setGuardEvents] = useState<AdminGuardEvent[]>([]);
  const [guardDeviceFilter, setGuardDeviceFilter] = useState<string>("all");
  const [role, setRole] = useState<string>("");
  const [liveMap, setLiveMap] = useState<LiveMapResponse | null>(null);
  const [commands, setCommands] = useState<GuardCommand[]>([]);
  const [commandStatusFilter, setCommandStatusFilter] = useState<string>("all");
  const [caseFiles, setCaseFiles] = useState<CaseFileListItem[]>([]);
  const [caseFileStatusFilter, setCaseFileStatusFilter] = useState<string>("all");
  const [selectedCaseFile, setSelectedCaseFile] = useState<CaseFileDetail | null>(null);
  const [caseFileLoading, setCaseFileLoading] = useState<boolean>(false);
  const [caseFileError, setCaseFileError] = useState<string>("");
  const [caseFileNotice, setCaseFileNotice] = useState<string>("");

  const [commandDeviceId, setCommandDeviceId] = useState<string>("");
  const [commandType, setCommandType] = useState<string>("request_checkin");
  const [commandReason, setCommandReason] = useState<string>("");
  const [commandExpiry, setCommandExpiry] = useState<string>("15");
  const [commandConfirmOpen, setCommandConfirmOpen] = useState<boolean>(false);
  const [commandBusy, setCommandBusy] = useState<boolean>(false);
  const [commandError, setCommandError] = useState<string>("");
  const [commandNotice, setCommandNotice] = useState<string>("");

  const [selectedIncident, setSelectedIncident] = useState<AdminIncident | null>(null);
  const [reviewDecision, setReviewDecision] = useState<string>("under_review");
  const [reviewNotes, setReviewNotes] = useState<string>("");

  const [newDocId, setNewDocId] = useState("");
  const [newDocTitle, setNewDocTitle] = useState("");
  const [newDocPublisher, setNewDocPublisher] = useState("");
  const [newDocUrl, setNewDocUrl] = useState("");
  const [newDocContent, setNewDocContent] = useState("");

  useEffect(() => {
    const saved = window.sessionStorage.getItem("guardian_admin_token");
    const savedRole = window.sessionStorage.getItem("guardian_admin_role");
    if (savedRole) setRole(savedRole);
    if (saved) {
      setToken(saved);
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
        const res = await apiFetch<{ access_token: string; role: string }>("/auth/login", {
          method: "POST",
          body: JSON.stringify({
            email: process.env.NEXT_PUBLIC_DEV_ADMIN_EMAIL || "admin@guardianai.app",
            password: process.env.NEXT_PUBLIC_DEV_ADMIN_PASSWORD || "",
          }),
        });
        if (cancelled) return;
        if (res.role !== "admin" && res.role !== "reviewer") {
          throw new Error("Dev auto-login account is not an admin or reviewer.");
        }
        window.sessionStorage.setItem("guardian_admin_token", res.access_token);
        window.sessionStorage.setItem("guardian_admin_role", res.role);
        setRole(res.role);
        setToken(res.access_token);
      } catch (err) {
        if (!cancelled) {
          setAuthError(err instanceof Error ? err.message : "Dev auto-login failed");
        }
      } finally {
        if (!cancelled) setAutoLoginPending(false);
      }
    })();
    return () => {
      cancelled = true;
    };
  }, [devAutoLogin]);

  const loadAllData = useCallback(async (authToken: string) => {
    setLoading(true);
    setError("");
    try {
      const [d, inc, kb, mon, logs, guard, guardLog, live, cmds, files] = await Promise.all([
        apiFetch<DashboardResponse>("/admin/dashboard", {}, authToken),
        apiFetch<AdminIncident[]>("/admin/incidents", {}, authToken),
        apiFetch<KnowledgeDoc[]>("/admin/knowledge", {}, authToken),
        apiFetch<AIMonitoring>("/admin/ai-monitoring", {}, authToken),
        apiFetch<AuditLogEntry[]>("/admin/audit-logs", {}, authToken),
        apiFetch<AdminGuardDevice[]>("/admin/guard/devices", {}, authToken),
        apiFetch<AdminGuardEvent[]>("/admin/guard/events?limit=100", {}, authToken),
        apiFetch<LiveMapResponse>("/admin/guard/live-map", {}, authToken),
        apiFetch<GuardCommand[]>("/admin/guard/commands?limit=50", {}, authToken),
        apiFetch<CaseFileListItem[]>("/admin/case-files?limit=200", {}, authToken),
      ]);
      setDashboard(d);
      setIncidents(inc);
      setKnowledge(kb);
      setMonitoring(mon);
      setAuditLogs(logs);
      setGuardDevices(guard);
      setGuardEvents(guardLog);
      setLiveMap(live);
      setCommands(cmds);
      setCaseFiles(files);
      setCommandDeviceId((current) => current || guard[0]?.id || "");
      try {
        const u = await apiFetch<AdminUser[]>("/admin/users", {}, authToken);
        setUsers(u);
      } catch {
        // Reviewers do not have admin-only /admin/users access
        setUsers([]);
      }
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to load backend data");
    } finally {
      setLoading(false);
    }
  }, []);

  useEffect(() => {
    if (token) {
      loadAllData(token);
    }
  }, [token, loadAllData]);

  useEffect(() => {
    if (!token) return;
    const poll = async () => {
      if (document.hidden) return;
      try {
        const live = await apiFetch<LiveMapResponse>("/admin/guard/live-map", {}, token);
        setLiveMap(live);
        if (tab === "guard") {
          const cmds = await apiFetch<GuardCommand[]>(
            "/admin/guard/commands?limit=50",
            {},
            token
          );
          setCommands(cmds);
        }
      } catch {
        // Ignore transient polling failures; manual Refresh still reports errors.
      }
    };
    const interval = window.setInterval(poll, 12000);
    return () => window.clearInterval(interval);
  }, [token, tab]);

  async function handleLogin(e: React.FormEvent) {
    e.preventDefault();
    setAuthError("");
    try {
      const res = await apiFetch<{ access_token: string; role: string }>("/auth/login", {
        method: "POST",
        body: JSON.stringify({ email, password }),
      });
      if (res.role !== "admin" && res.role !== "reviewer") {
        setAuthError("Access denied: Reviewer or Admin role is required.");
        return;
      }
      window.sessionStorage.setItem("guardian_admin_token", res.access_token);
      window.sessionStorage.setItem("guardian_admin_role", res.role);
      setRole(res.role);
      setToken(res.access_token);
    } catch (err) {
      setAuthError(err instanceof Error ? err.message : "Authentication failed");
    }
  }

  function handleLogout() {
    window.sessionStorage.removeItem("guardian_admin_token");
    window.sessionStorage.removeItem("guardian_admin_role");
    setToken("");
    setRole("");
    setDashboard(null);
    setLiveMap(null);
    setCaseFiles([]);
    setSelectedCaseFile(null);
    setCommands([]);
  }

  async function submitReview(e: React.FormEvent) {
    e.preventDefault();
    if (!selectedIncident || !reviewNotes.trim()) return;
    await apiFetch(
      `/admin/incidents/${selectedIncident.id}/review`,
      {
        method: "POST",
        body: JSON.stringify({ decision: reviewDecision, notes: reviewNotes }),
      },
      token
    );
    setReviewNotes("");
    setSelectedIncident(null);
    await loadAllData(token);
  }

  async function toggleDoc(id: string) {
    await apiFetch(`/admin/knowledge/${id}/toggle`, { method: "POST" }, token);
    await loadAllData(token);
  }

  async function reindexDoc(id: string) {
    await apiFetch(`/admin/knowledge/${id}/reindex`, { method: "POST" }, token);
    await loadAllData(token);
  }

  async function addKnowledgeDoc(e: React.FormEvent) {
    e.preventDefault();
    await apiFetch(
      "/admin/knowledge",
      {
        method: "POST",
        body: JSON.stringify({
          id: newDocId,
          title: newDocTitle,
          publisher: newDocPublisher,
          source_url: newDocUrl,
          last_verified: new Date().toISOString().slice(0, 10),
          language: "bilingual",
          jurisdiction: "BD",
          content: newDocContent,
        }),
      },
      token
    );
    setNewDocId("");
    setNewDocTitle("");
    setNewDocPublisher("");
    setNewDocUrl("");
    setNewDocContent("");
    await loadAllData(token);
  }

  async function updateUserRole(userId: string, role: "user" | "reviewer" | "admin") {
    await apiFetch(
      `/admin/users/${userId}/role`,
      { method: "PATCH", body: JSON.stringify({ role }) },
      token
    );
    await loadAllData(token);
  }

  async function refreshLiveMap() {
    try {
      const live = await apiFetch<LiveMapResponse>("/admin/guard/live-map", {}, token);
      setLiveMap(live);
    } catch {
      // Polling refresh is best-effort; manual Refresh reports errors.
    }
  }

  async function refreshCaseFiles() {
    try {
      const files = await apiFetch<CaseFileListItem[]>("/admin/case-files?limit=200", {}, token);
      setCaseFiles(files);
    } catch {
      // Polling refresh is best-effort; manual Refresh reports errors.
    }
  }

  async function openCaseFile(incidentId: string) {
    setTab("casefiles");
    setCaseFileLoading(true);
    setCaseFileError("");
    setCaseFileNotice("");
    try {
      const detail = await apiFetch<CaseFileDetail>(
        `/admin/incidents/${incidentId}/case-file`,
        {},
        token
      );
      setSelectedCaseFile(detail);
    } catch (err) {
      setCaseFileError(err instanceof Error ? err.message : "Failed to load case file");
      setSelectedCaseFile(null);
    } finally {
      setCaseFileLoading(false);
    }
  }

  async function regenerateCaseFile(incidentId: string) {
    setCaseFileError("");
    setCaseFileNotice("");
    try {
      await apiFetch(`/admin/case-files/${incidentId}/regenerate`, { method: "POST" }, token);
      setCaseFileNotice("AI enhancement queued. Refreshing the case file in a few seconds...");
      window.setTimeout(async () => {
        await openCaseFile(incidentId);
        await refreshCaseFiles();
      }, 4000);
    } catch (err) {
      setCaseFileError(err instanceof Error ? err.message : "Failed to queue regeneration");
    }
  }

  function openCommandComposer(
    deviceId: string,
    command: "request_checkin" | "request_location_ping"
  ) {
    setCommandDeviceId(deviceId || guardDevices[0]?.id || "");
    setCommandType(command);
    setCommandReason("");
    setCommandExpiry("15");
    setCommandError("");
    setCommandNotice("");
    setCommandConfirmOpen(false);
  }

  function reviewGuardCommand(e: React.FormEvent) {
    e.preventDefault();
    setCommandError("");
    setCommandNotice("");
    if (!commandDeviceId) {
      setCommandError("Select a Guard device.");
      return;
    }
    if (commandReason.trim().length < 3) {
      setCommandError("A reason of at least 3 characters is required.");
      return;
    }
    const expiry = Number(commandExpiry);
    if (!Number.isFinite(expiry) || expiry < 1 || expiry > 1440) {
      setCommandError("Expiry must be between 1 and 1440 minutes.");
      return;
    }
    setCommandConfirmOpen(true);
  }

  async function submitGuardCommand() {
    setCommandBusy(true);
    setCommandError("");
    try {
      const res = await apiFetch<GuardCommandCreateResponse>(
        "/admin/guard/commands",
        {
          method: "POST",
          body: JSON.stringify({
            device_id: commandDeviceId,
            command: commandType,
            reason: commandReason.trim(),
            expires_in_minutes: Number(commandExpiry),
          }),
        },
        token
      );
      setCommandConfirmOpen(false);
      setCommandNotice(res.note || "Command queued for the next device telemetry sync.");
      setCommandReason("");
      await loadAllData(token);
    } catch (err) {
      setCommandConfirmOpen(false);
      setCommandError(err instanceof Error ? err.message : "Failed to queue command");
    } finally {
      setCommandBusy(false);
    }
  }

  async function cancelGuardCommand(commandId: string) {
    setCommandError("");
    try {
      await apiFetch(`/admin/guard/commands/${commandId}/cancel`, { method: "POST" }, token);
      const cmds = await apiFetch<GuardCommand[]>(
        "/admin/guard/commands?limit=50",
        {},
        token
      );
      setCommands(cmds);
    } catch (err) {
      setCommandError(err instanceof Error ? err.message : "Failed to cancel command");
    }
  }

  if (!token) {
    if (autoLoginPending) {
      return (
        <main className="flex min-h-screen items-center justify-center bg-[#050505] p-6">
          <div className="flex items-center gap-3 rounded-2xl border border-[#262626] bg-[#171717] px-6 py-5 text-sm text-[#9CA3AF]">
            <RefreshCw className="h-4 w-4 animate-spin text-[#B6FF55]" />
            Opening development console...
          </div>
        </main>
      );
    }
    return (
      <main className="flex min-h-screen items-center justify-center bg-[#050505] p-6">
        <div className="w-full max-w-md rounded-2xl border border-[#262626] bg-[#171717] p-8 shadow-2xl">
          <div className="mb-6 flex items-center gap-3">
            <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-[#B6FF55]/15 text-[#B6FF55]">
              <Shield className="h-6 w-6" />
            </div>
            <div>
              <h1 className="text-xl font-semibold text-[#F5F7F2]">Guardian AI Console</h1>
              <p className="text-xs text-[#9CA3AF]">Reviewer & Administration Portal</p>
            </div>
          </div>

          <form onSubmit={handleLogin} className="space-y-4">
            <div>
              <label className="mb-1 block text-xs text-[#9CA3AF]">Reviewer / Admin Email</label>
              <input
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
                className="w-full rounded-xl border border-[#262626] bg-[#111111] px-4 py-3 text-sm text-[#F5F7F2] focus:border-[#B6FF55] focus:outline-none"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs text-[#9CA3AF]">Password</label>
              <input
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
                placeholder="Enter reviewer password"
                className="w-full rounded-xl border border-[#262626] bg-[#111111] px-4 py-3 text-sm text-[#F5F7F2] focus:border-[#B6FF55] focus:outline-none"
              />
            </div>
            {authError && (
              <p className="rounded-lg bg-red-500/10 p-3 text-xs text-red-400">{authError}</p>
            )}
            <button
              type="submit"
              className="w-full rounded-xl bg-[#B6FF55] py-3 text-sm font-semibold text-[#050505] transition hover:brightness-105"
            >
              Sign In to Admin Console
            </button>
          </form>
        </div>
      </main>
    );
  }

  const filteredGuardEvents =
    guardDeviceFilter === "all"
      ? guardEvents
      : guardEvents.filter((event) => event.device_id === guardDeviceFilter);

  const emergencies = liveMap?.emergencies ?? [];
  const isAdmin = role === "admin";
  const filteredCommands =
    commandStatusFilter === "all"
      ? commands
      : commands.filter((command) => command.status === commandStatusFilter);
  const filteredCaseFiles =
    caseFileStatusFilter === "all"
      ? caseFiles
      : caseFiles.filter((file) => file.incident_status === caseFileStatusFilter);
  const caseFilePayload = (selectedCaseFile?.structured_payload || {}) as CaseFilePayload;
  const deviceLabel = (deviceId: string) =>
    guardDevices.find((device) => device.id === deviceId)?.label ||
    liveMap?.devices.find((device) => device.id === deviceId)?.label ||
    deviceId.slice(0, 8);
  const commandStatusClass = (status: string) =>
    status === "acknowledged"
      ? "bg-[#B6FF55]/15 text-[#B6FF55]"
      : status === "pending" || status === "delivered"
        ? "bg-amber-500/15 text-amber-300"
        : status === "failed" || status === "expired"
          ? "bg-red-500/15 text-red-400"
          : "bg-[#262626] text-[#9CA3AF]";
  const caseFileStatusClass = (status: string) =>
    status === "ai_enhanced"
      ? "bg-[#B6FF55]/15 text-[#B6FF55]"
      : status === "on_device_draft" || status === "manual_draft"
        ? "bg-amber-500/15 text-amber-300"
        : "bg-[#262626] text-[#9CA3AF]";

  const navItems: Array<{ id: TabId; label: string; icon: React.ReactNode }> = [
    { id: "overview", label: "Overview", icon: <Activity className="h-4 w-4" /> },
    { id: "incidents", label: "Incident Review", icon: <FileWarning className="h-4 w-4" /> },
    { id: "guard", label: "Guard Devices", icon: <Smartphone className="h-4 w-4" /> },
    { id: "live", label: "Live Map", icon: <Map className="h-4 w-4" /> },
    { id: "casefiles", label: "Case Files", icon: <FileText className="h-4 w-4" /> },
    { id: "users", label: "Users & Roles", icon: <Users className="h-4 w-4" /> },
    { id: "knowledge", label: "Knowledge Base", icon: <BookOpen className="h-4 w-4" /> },
    { id: "monitoring", label: "AI & ML Monitor", icon: <Cpu className="h-4 w-4" /> },
    { id: "audit", label: "Audit Logs", icon: <Lock className="h-4 w-4" /> },
  ];

  return (
    <div className="flex min-h-screen bg-[#050505] text-[#F5F7F2]">
      <aside className="hidden w-64 flex-col border-r border-[#262626] bg-[#111111] p-5 md:flex">
        <div className="mb-8 flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-[#B6FF55] text-[#050505]">
            <Shield className="h-5 w-5" />
          </div>
          <div>
            <p className="text-sm font-bold tracking-tight">Guardian AI</p>
            <p className="text-[11px] text-[#9CA3AF]">Admin & Review</p>
          </div>
        </div>

        <nav className="flex-1 space-y-1.5">
          {navItems.map((item) => (
            <button
              key={item.id}
              onClick={() => setTab(item.id)}
              className={`flex w-full items-center gap-3 rounded-xl px-3.5 py-2.5 text-sm transition ${
                tab === item.id
                  ? "bg-[#B6FF55]/15 font-semibold text-[#B6FF55]"
                  : "text-[#9CA3AF] hover:bg-[#171717] hover:text-[#F5F7F2]"
              }`}
            >
              {item.icon}
              {item.label}
            </button>
          ))}
        </nav>

        <button
          onClick={handleLogout}
          className="mt-6 flex items-center gap-2 rounded-xl border border-[#262626] px-3.5 py-2.5 text-xs text-[#9CA3AF] hover:border-red-500/40 hover:text-red-400"
        >
          <LogOut className="h-4 w-4" /> Sign Out
        </button>
      </aside>

      <main className="flex-1 p-5 md:p-8">
        {emergencies.length > 0 && (
          <div className="sticky top-0 z-40 mb-5 flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-red-500/50 bg-red-950/90 px-4 py-3 shadow-lg backdrop-blur">
            <div className="flex items-center gap-3">
              <span className="relative flex h-3 w-3">
                <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-red-400 opacity-75" />
                <span className="relative inline-flex h-3 w-3 rounded-full bg-red-500" />
              </span>
              <div>
                <p className="text-sm font-semibold text-red-100">
                  {emergencies.length} active Guard {emergencies.length === 1 ? "emergency" : "emergencies"}
                </p>
                <p className="text-xs text-red-300/80">
                  {emergencies
                    .slice(0, 2)
                    .map((emergency) => `${emergency.title} (${emergency.device_label || "device"})`)
                    .join(" • ")}
                  {emergencies.length > 2 ? ` • +${emergencies.length - 2} more` : ""}
                </p>
              </div>
            </div>
            <div className="flex flex-wrap gap-2">
              <button
                onClick={() => setTab("live")}
                className="rounded-lg border border-red-400/50 bg-red-500/20 px-3 py-1.5 text-xs font-semibold text-red-100 hover:bg-red-500/30"
              >
                Open live map
              </button>
              <button
                onClick={() => openCaseFile(emergencies[0].incident_id)}
                className="rounded-lg bg-red-500 px-3 py-1.5 text-xs font-semibold text-white hover:brightness-110"
              >
                View case file
              </button>
            </div>
          </div>
        )}
        <header className="mb-6 flex flex-wrap items-center justify-between gap-4">
          <div>
            <h1 className="text-2xl font-bold tracking-tight">
              {navItems.find((n) => n.id === tab)?.label}
            </h1>
            <p className="text-xs text-[#9CA3AF]">
              Live database records • Reviewer decisions never auto-submit police reports
            </p>
          </div>
          <div className="flex items-center gap-2">
            <button
              onClick={() => loadAllData(token)}
              disabled={loading}
              className="flex items-center gap-2 rounded-xl border border-[#262626] bg-[#171717] px-4 py-2 text-xs font-medium hover:border-[#B6FF55]/50"
            >
              <RefreshCw className={`h-3.5 w-3.5 ${loading ? "animate-spin" : ""}`} />
              Refresh
            </button>
          </div>
        </header>

        <div className="mb-5 flex gap-2 overflow-x-auto md:hidden">
          {navItems.map((item) => (
            <button
              key={item.id}
              onClick={() => setTab(item.id)}
              className={`whitespace-nowrap rounded-lg px-3 py-1.5 text-xs ${
                tab === item.id ? "bg-[#B6FF55] font-semibold text-[#050505]" : "bg-[#171717] text-[#9CA3AF]"
              }`}
            >
              {item.label}
            </button>
          ))}
        </div>

        {error && (
          <div className="mb-6 rounded-xl border border-red-500/30 bg-red-500/10 p-4 text-sm text-red-300">
            {error}
          </div>
        )}

        {tab === "overview" && dashboard && (
          <div className="space-y-6">
            <div className="grid gap-4 sm:grid-cols-2 lg:grid-cols-3">
              {[
                { label: "Total Incidents", val: dashboard.metrics.total_incidents },
                { label: "Active Incidents", val: dashboard.metrics.active_incidents },
                { label: "Awaiting Review", val: dashboard.metrics.awaiting_review },
                { label: "Closed / Approved", val: dashboard.metrics.closed_incidents },
                { label: "Guard Devices Online", val: dashboard.metrics.guard_devices_online ?? 0 },
                { label: "Active Lockdowns", val: dashboard.metrics.guard_lockdowns_active ?? 0 },
              ].map((kpi) => (
                <div key={kpi.label} className="rounded-2xl border border-[#262626] bg-[#171717] p-5">
                  <p className="text-xs text-[#9CA3AF]">{kpi.label}</p>
                  <p className="mt-2 text-3xl font-bold text-[#B6FF55]">{kpi.val}</p>
                </div>
              ))}
            </div>

            <div className="grid gap-6 lg:grid-cols-2">
              <div className="rounded-2xl border border-[#262626] bg-[#171717] p-5">
                <h2 className="mb-4 text-sm font-semibold">Incident Status Breakdown</h2>
                {Object.keys(dashboard.status_breakdown).length === 0 ? (
                  <p className="text-xs text-[#9CA3AF]">No incidents recorded yet.</p>
                ) : (
                  <div className="space-y-3">
                    {Object.entries(dashboard.status_breakdown).map(([status, count]) => (
                      <div key={status}>
                        <div className="mb-1 flex justify-between text-xs">
                          <span className="capitalize text-[#F5F7F2]">{status.replace(/_/g, " ")}</span>
                          <span className="text-[#B6FF55]">{count}</span>
                        </div>
                        <div className="h-2 rounded-full bg-[#111111]">
                          <div
                            className="h-2 rounded-full bg-[#B6FF55]"
                            style={{
                              width: `${Math.min(
                                100,
                                (count / Math.max(1, dashboard.metrics.total_incidents)) * 100
                              )}%`,
                            }}
                          />
                        </div>
                      </div>
                    ))}
                  </div>
                )}
              </div>

              <div className="rounded-2xl border border-[#262626] bg-[#171717] p-5">
                <h2 className="mb-4 text-sm font-semibold">System & Synchronization Health</h2>
                <div className="space-y-2 text-xs">
                  <div className="flex justify-between rounded-xl bg-[#111111] p-3">
                    <span className="text-[#9CA3AF]">Database Connection</span>
                    <span className="font-medium text-[#B6FF55]">{dashboard.system_health.database}</span>
                  </div>
                  <div className="flex justify-between rounded-xl bg-[#111111] p-3">
                    <span className="text-[#9CA3AF]">ML Model Version</span>
                    <span className="font-mono text-[#F5F7F2]">
                      {dashboard.system_health.ml_model_version}
                    </span>
                  </div>
                  <div className="flex justify-between rounded-xl bg-[#111111] p-3">
                    <span className="text-[#9CA3AF]">Outbox Events Synced</span>
                    <span className="font-medium text-[#F5F7F2]">
                      {dashboard.metrics.total_synced_outbox_events}
                    </span>
                  </div>
                </div>
              </div>
            </div>
          </div>
        )}

        {tab === "incidents" && (
          <div className="grid gap-6 lg:grid-cols-3">
            <div className="space-y-3 lg:col-span-2">
              {incidents.length === 0 ? (
                <div className="rounded-2xl border border-[#262626] bg-[#171717] p-8 text-center text-sm text-[#9CA3AF]">
                  No incidents in the database yet.
                </div>
              ) : (
                incidents.map((inc) => (
                  <button
                    key={inc.id}
                    onClick={() => {
                      setSelectedIncident(inc);
                      setReviewDecision(
                        inc.status === "submitted_for_review" ? "under_review" : "approved"
                      );
                    }}
                    className={`w-full rounded-2xl border p-4 text-left transition ${
                      selectedIncident?.id === inc.id
                        ? "border-[#B6FF55] bg-[#1E2D0F]/40"
                        : "border-[#262626] bg-[#171717] hover:border-[#3A3A3A]"
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-semibold text-[#F5F7F2]">{inc.title}</span>
                      <span className="rounded-full bg-[#B6FF55]/15 px-2.5 py-0.5 text-[11px] font-medium text-[#B6FF55]">
                        {inc.status}
                      </span>
                    </div>
                    <p className="mt-1 text-xs text-[#9CA3AF]">
                      {inc.category} • {inc.device_brand || "Device N/A"} {inc.device_model || ""} • IMEI:{" "}
                      {inc.imei_masked || "Not provided"}
                    </p>
                    {inc.missing_fields.length > 0 && (
                      <p className="mt-2 text-[11px] text-amber-400">
                        Missing: {inc.missing_fields.join(", ")}
                      </p>
                    )}
                  </button>
                ))
              )}
            </div>

            <div className="rounded-2xl border border-[#262626] bg-[#171717] p-5">
              {selectedIncident ? (
                <form onSubmit={submitReview} className="space-y-4">
                  <h2 className="text-base font-semibold">Internal Review Decision</h2>
                  <p className="text-xs text-[#9CA3AF]">{selectedIncident.title}</p>
                  <button
                    type="button"
                    onClick={() => openCaseFile(selectedIncident.id)}
                    className="flex items-center gap-2 rounded-lg border border-[#B6FF55]/40 bg-[#B6FF55]/10 px-3 py-1.5 text-xs font-medium text-[#B6FF55] hover:bg-[#B6FF55]/20"
                  >
                    <FileText className="h-3.5 w-3.5" /> Open case file
                  </button>
                  {selectedIncident.ai_summary && (
                    <div className="rounded-xl bg-[#111111] p-3 text-xs text-[#D1D5DB]">
                      <span className="mb-1 block font-semibold text-[#B6FF55]">AI Summary</span>
                      {selectedIncident.ai_summary}
                    </div>
                  )}
                  <div>
                    <label className="mb-1 block text-xs text-[#9CA3AF]">Decision</label>
                    <select
                      value={reviewDecision}
                      onChange={(e) => setReviewDecision(e.target.value)}
                      className="w-full rounded-xl border border-[#262626] bg-[#111111] px-3 py-2.5 text-sm"
                    >
                      <option value="under_review">Mark Under Review</option>
                      <option value="additional_info_requested">Request Additional Info</option>
                      <option value="approved">Approve Internal Draft</option>
                      <option value="closed">Close Internal Review</option>
                    </select>
                  </div>
                  <div>
                    <label className="mb-1 block text-xs text-[#9CA3AF]">Reviewer Notes</label>
                    <textarea
                      value={reviewNotes}
                      onChange={(e) => setReviewNotes(e.target.value)}
                      required
                      rows={3}
                      placeholder="Guidance or correction requested..."
                      className="w-full rounded-xl border border-[#262626] bg-[#111111] p-3 text-sm"
                    />
                  </div>
                  <button
                    type="submit"
                    className="flex w-full items-center justify-center gap-2 rounded-xl bg-[#B6FF55] py-2.5 text-sm font-semibold text-[#050505]"
                  >
                    <CheckCircle2 className="h-4 w-4" /> Save Review Decision
                  </button>
                </form>
              ) : (
                <p className="text-xs text-[#9CA3AF]">
                  Select an incident from the queue to inspect AI summary, missing fields, and record a review decision.
                </p>
              )}
            </div>
          </div>
        )}

        {tab === "users" && (
          <div className="rounded-2xl border border-[#262626] bg-[#171717] p-5">
            {users.length === 0 ? (
              <p className="text-sm text-[#9CA3AF]">Admin role required to view user directory.</p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="border-b border-[#262626] text-[#9CA3AF]">
                    <tr>
                      <th className="py-2">Name</th>
                      <th className="py-2">Email</th>
                      <th className="py-2">Role</th>
                      <th className="py-2">Language</th>
                      <th className="py-2">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-[#262626]">
                    {users.map((u) => (
                      <tr key={u.id}>
                        <td className="py-3 font-medium">{u.full_name}</td>
                        <td className="py-3 text-[#9CA3AF]">{u.email}</td>
                        <td className="py-3">
                          <span className="rounded bg-[#202020] px-2 py-0.5 text-[#B6FF55]">
                            {u.role}
                          </span>
                        </td>
                        <td className="py-3 uppercase">{u.preferred_language}</td>
                        <td className="py-3">
                          <select
                            value={u.role}
                            onChange={(e) =>
                              updateUserRole(u.id, e.target.value as "user" | "reviewer" | "admin")
                            }
                            className="rounded-lg border border-[#262626] bg-[#111111] px-2 py-1 text-xs"
                          >
                            <option value="user">user</option>
                            <option value="reviewer">reviewer</option>
                            <option value="admin">admin</option>
                          </select>
                        </td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </div>
        )}

        {tab === "knowledge" && (
          <div className="grid gap-6 lg:grid-cols-3">
            <div className="space-y-3 lg:col-span-2">
              {knowledge.map((doc) => (
                <div
                  key={doc.id}
                  className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-[#262626] bg-[#171717] p-4"
                >
                  <div>
                    <p className="text-sm font-semibold">{doc.title}</p>
                    <p className="text-xs text-[#9CA3AF]">
                      {doc.publisher} • Verified {doc.last_verified} • {doc.jurisdiction}
                    </p>
                  </div>
                  <div className="flex gap-2">
                    <button
                      onClick={() => reindexDoc(doc.id)}
                      className="rounded-lg border border-[#262626] bg-[#202020] px-3 py-1.5 text-xs hover:border-[#B6FF55]"
                    >
                      Re-index
                    </button>
                    <button
                      onClick={() => toggleDoc(doc.id)}
                      className={`rounded-lg px-3 py-1.5 text-xs font-medium ${
                        doc.is_active
                          ? "bg-[#B6FF55]/15 text-[#B6FF55]"
                          : "bg-red-500/15 text-red-400"
                      }`}
                    >
                      {doc.is_active ? "Active" : "Disabled"}
                    </button>
                  </div>
                </div>
              ))}
            </div>
            <form
              onSubmit={addKnowledgeDoc}
              className="space-y-3 rounded-2xl border border-[#262626] bg-[#171717] p-5"
            >
              <h2 className="text-sm font-semibold">Add Verified Source</h2>
              <input
                value={newDocId}
                onChange={(e) => setNewDocId(e.target.value)}
                placeholder="Doc ID (e.g. btrc_notice_08)"
                required
                className="w-full rounded-xl border border-[#262626] bg-[#111111] px-3 py-2 text-xs"
              />
              <input
                value={newDocTitle}
                onChange={(e) => setNewDocTitle(e.target.value)}
                placeholder="Document Title"
                required
                className="w-full rounded-xl border border-[#262626] bg-[#111111] px-3 py-2 text-xs"
              />
              <input
                value={newDocPublisher}
                onChange={(e) => setNewDocPublisher(e.target.value)}
                placeholder="Official Publisher"
                required
                className="w-full rounded-xl border border-[#262626] bg-[#111111] px-3 py-2 text-xs"
              />
              <input
                value={newDocUrl}
                onChange={(e) => setNewDocUrl(e.target.value)}
                placeholder="https://..."
                required
                className="w-full rounded-xl border border-[#262626] bg-[#111111] px-3 py-2 text-xs"
              />
              <textarea
                value={newDocContent}
                onChange={(e) => setNewDocContent(e.target.value)}
                placeholder="Verified guidance text..."
                rows={4}
                required
                className="w-full rounded-xl border border-[#262626] bg-[#111111] p-3 text-xs"
              />
              <button
                type="submit"
                className="w-full rounded-xl bg-[#B6FF55] py-2.5 text-xs font-semibold text-[#050505]"
              >
                Ingest & Index Document
              </button>
            </form>
          </div>
        )}

        {tab === "monitoring" && monitoring && (
          <div className="grid gap-4 md:grid-cols-2">
            <div className="rounded-2xl border border-[#262626] bg-[#171717] p-5">
              <h2 className="mb-3 text-sm font-semibold">LLM Provider Telemetry</h2>
              <div className="space-y-2 text-xs">
                <p>Primary Provider: <span className="text-[#B6FF55]">{monitoring.llm_config.primary_provider}</span> ({monitoring.llm_config.groq_model})</p>
                <p>Fallback Provider: <span className="text-[#F5F7F2]">{monitoring.llm_config.fallback_provider}</span> ({monitoring.llm_config.gemini_model})</p>
                <p>Total Requests: {monitoring.ai_stats.total_requests}</p>
                <p>Fallback Activations: {monitoring.ai_stats.fallback_requests}</p>
                <p>Avg Latency: {monitoring.ai_stats.avg_latency_ms} ms</p>
                <p>Total Tokens: {monitoring.ai_stats.total_tokens}</p>
              </div>
            </div>
            <div className="rounded-2xl border border-[#262626] bg-[#171717] p-5">
              <h2 className="mb-3 text-sm font-semibold">ML Model Inference Stats</h2>
              <div className="space-y-2 text-xs">
                <p>Model Version: <span className="font-mono text-[#B6FF55]">{monitoring.ml_stats.model_version}</span></p>
                <p>Activity Classifier: {monitoring.ml_stats.best_activity_classifier}</p>
                <p>Anomaly Detector: {monitoring.ml_stats.best_anomaly_detector}</p>
                <p>Models Loaded: {monitoring.ml_stats.models_loaded ? "Yes" : "No"}</p>
                <p>Logged Inferences: {monitoring.ml_stats.total_inferences}</p>
              </div>
            </div>
          </div>
        )}

        {tab === "guard" && (
          <div className="space-y-6">
            <div className="grid gap-4 sm:grid-cols-4">
              {[
                { label: "Registered Devices", val: guardDevices.length },
                { label: "Online (10 min)", val: guardDevices.filter((d) => d.online).length },
                { label: "Lockdowns Active", val: guardDevices.filter((d) => d.lockdown_active).length },
                {
                  label: "Degraded Defence",
                  val: guardDevices.filter((d) => d.armed && !d.accessibility_enabled).length,
                },
              ].map((kpi) => (
                <div key={kpi.label} className="rounded-2xl border border-[#262626] bg-[#171717] p-5">
                  <p className="text-xs text-[#9CA3AF]">{kpi.label}</p>
                  <p className="mt-2 text-3xl font-bold text-[#B6FF55]">{kpi.val}</p>
                </div>
              ))}
            </div>

            {guardDevices.length === 0 ? (
              <div className="rounded-2xl border border-[#262626] bg-[#171717] p-8 text-center">
                <p className="text-sm text-[#9CA3AF]">
                  No Guard heartbeats yet. Devices appear after an authorized app session syncs.
                </p>
              </div>
            ) : (
              <div className="grid gap-4 lg:grid-cols-2">
                {guardDevices.map((device) => {
                  const capabilities = [
                    { label: "Lock", ready: device.secure_lock },
                    { label: "Admin", ready: device.device_admin },
                    { label: "Power/Vol", ready: device.accessibility_enabled },
                    { label: "Overlay", ready: device.overlay_enabled },
                  ];
                  return (
                    <div
                      key={device.id}
                      className={`rounded-2xl border p-5 ${
                        device.lockdown_active
                          ? "border-red-500/50 bg-red-500/5"
                          : "border-[#262626] bg-[#171717]"
                      }`}
                    >
                      <div className="flex flex-wrap items-start justify-between gap-3">
                        <div>
                          <p className="font-semibold text-[#F5F7F2]">
                            {device.label || `${device.brand || ""} ${device.model || ""}`.trim() || "Android device"}
                          </p>
                          <p className="text-xs text-[#9CA3AF]">
                            {device.user_name || device.user_email || device.user_id}
                          </p>
                          <p className="mt-1 font-mono text-[11px] text-[#6B7280]">
                            {device.device_fingerprint.slice(0, 18)}...
                          </p>
                        </div>
                        <div className="flex flex-wrap gap-2">
                          <span
                            className={`rounded-full px-2.5 py-0.5 text-[11px] font-medium ${
                              device.online
                                ? "bg-[#B6FF55]/15 text-[#B6FF55]"
                                : "bg-[#262626] text-[#9CA3AF]"
                            }`}
                          >
                            {device.online ? "Online" : "Offline"}
                          </span>
                          {device.armed && (
                            <span className="rounded-full bg-[#B6FF55]/15 px-2.5 py-0.5 text-[11px] font-medium text-[#B6FF55]">
                              Armed
                            </span>
                          )}
                          {device.lockdown_active && (
                            <span className="rounded-full bg-red-500/15 px-2.5 py-0.5 text-[11px] font-semibold text-red-400">
                              Lockdown active
                            </span>
                          )}
                        </div>
                      </div>

                      <div className="mt-3 grid grid-cols-4 gap-2">
                        {capabilities.map((cap) => (
                          <div
                            key={cap.label}
                            className={`rounded-xl px-2 py-1.5 text-center text-[11px] ${
                              cap.ready
                                ? "bg-[#B6FF55]/10 text-[#B6FF55]"
                                : "bg-[#111111] text-[#6B7280]"
                            }`}
                          >
                            {cap.label}
                          </div>
                        ))}
                      </div>

                      <div className="mt-3 flex flex-wrap gap-x-4 gap-y-1 text-[11px] text-[#9CA3AF]">
                        <span>Android {device.android_version || "?"}</span>
                        <span>App {device.app_version || "?"}</span>
                        <span>Battery {device.battery_percent != null ? `${device.battery_percent}%` : "?"}</span>
                        <span>{device.network_type || "network ?"}</span>
                        <span>SIM {device.sim_state || "?"}</span>
                        <span>
                          Seen{" "}
                          {device.seconds_since_seen != null
                            ? `${Math.max(0, Math.floor(device.seconds_since_seen / 60))}m ago`
                            : "never"}
                        </span>
                      </div>

                      <div className="mt-4 flex flex-wrap items-center justify-between gap-3">
                        <p className="text-[11px] text-[#6B7280]">
                          {device.pending_commands > 0
                            ? `${device.pending_commands} command(s) queued`
                            : "Monitoring only • privileged actions need local PIN"}
                        </p>
                        <div className="flex flex-wrap gap-2">
                          <button
                            onClick={() => openCommandComposer(device.id, "request_checkin")}
                            className="rounded-lg border border-[#B6FF55]/40 bg-[#B6FF55]/10 px-3 py-1.5 text-xs font-medium text-[#B6FF55] hover:bg-[#B6FF55]/20"
                          >
                            Request check-in
                          </button>
                          {isAdmin && (
                            <button
                              onClick={() =>
                                openCommandComposer(device.id, "request_location_ping")
                              }
                              className="rounded-lg border border-[#60A5FA]/40 bg-[#60A5FA]/10 px-3 py-1.5 text-xs font-medium text-[#60A5FA] hover:bg-[#60A5FA]/20"
                            >
                              Location ping
                            </button>
                          )}
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}

            <div className="rounded-2xl border border-[#262626] bg-[#171717] p-5">
              <div className="mb-4">
                <h2 className="text-sm font-semibold">Guard Command Center</h2>
                <p className="text-xs text-[#9CA3AF]">
                  Every command requires a reason and is audited. Check-ins are available to
                  reviewers; location pings are admin-only and accepted while Guard is armed.
                </p>
              </div>
              <form onSubmit={reviewGuardCommand} className="grid gap-3 lg:grid-cols-4">
                <label className="block text-xs text-[#9CA3AF]">
                  Device
                  <select
                    value={commandDeviceId}
                    onChange={(e) => setCommandDeviceId(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-[#262626] bg-[#111111] px-3 py-2 text-xs text-[#F5F7F2]"
                  >
                    <option value="">Select device</option>
                    {guardDevices.map((device) => (
                      <option key={device.id} value={device.id}>
                        {device.label || device.user_email || device.id.slice(0, 8)}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="block text-xs text-[#9CA3AF]">
                  Command
                  <select
                    value={commandType}
                    onChange={(e) => setCommandType(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-[#262626] bg-[#111111] px-3 py-2 text-xs text-[#F5F7F2]"
                  >
                    <option value="request_checkin">Check-in request</option>
                    {isAdmin && (
                      <option value="request_location_ping">Location ping (admin only)</option>
                    )}
                  </select>
                </label>
                <label className="block text-xs text-[#9CA3AF]">
                  Expires in (minutes)
                  <input
                    type="number"
                    min={1}
                    max={1440}
                    value={commandExpiry}
                    onChange={(e) => setCommandExpiry(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-[#262626] bg-[#111111] px-3 py-2 text-xs text-[#F5F7F2]"
                  />
                </label>
                <label className="block text-xs text-[#9CA3AF] lg:col-span-4">
                  Reason (stored in command history and audit log)
                  <textarea
                    value={commandReason}
                    onChange={(e) => setCommandReason(e.target.value)}
                    rows={2}
                    minLength={3}
                    maxLength={500}
                    required
                    placeholder="Why is this command needed?"
                    className="mt-1 w-full rounded-xl border border-[#262626] bg-[#111111] px-3 py-2 text-xs text-[#F5F7F2]"
                  />
                </label>
                <div className="flex flex-wrap items-center justify-between gap-3 lg:col-span-4">
                  <p className="text-[11px] text-amber-400/80">
                    Queued until the next device telemetry sync (up to 15 minutes).
                  </p>
                  <button
                    type="submit"
                    className="flex items-center gap-2 rounded-xl bg-[#B6FF55] px-4 py-2 text-xs font-semibold text-[#050505] hover:brightness-105"
                  >
                    <Send className="h-3.5 w-3.5" /> Review command
                  </button>
                </div>
              </form>
              {commandError && (
                <p className="mt-3 rounded-lg bg-red-500/10 p-3 text-xs text-red-400">
                  {commandError}
                </p>
              )}
              {commandNotice && (
                <p className="mt-3 rounded-lg bg-[#B6FF55]/10 p-3 text-xs text-[#B6FF55]">
                  {commandNotice}
                </p>
              )}

              <div className="mt-5">
                <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
                  <h3 className="text-xs font-semibold text-[#F5F7F2]">Command history</h3>
                  <select
                    value={commandStatusFilter}
                    onChange={(e) => setCommandStatusFilter(e.target.value)}
                    className="rounded-xl border border-[#262626] bg-[#111111] px-3 py-1.5 text-xs"
                  >
                    <option value="all">All statuses</option>
                    <option value="pending">Pending</option>
                    <option value="delivered">Delivered</option>
                    <option value="acknowledged">Acknowledged</option>
                    <option value="failed">Failed</option>
                    <option value="cancelled">Cancelled</option>
                    <option value="expired">Expired</option>
                  </select>
                </div>
                {filteredCommands.length === 0 ? (
                  <p className="text-xs text-[#9CA3AF]">No commands queued yet.</p>
                ) : (
                  <div className="overflow-x-auto">
                    <table className="w-full text-left text-xs">
                      <thead className="border-b border-[#262626] text-[#9CA3AF]">
                        <tr>
                          <th className="py-2">Requested</th>
                          <th className="py-2">Device</th>
                          <th className="py-2">Command</th>
                          <th className="py-2">Reason</th>
                          <th className="py-2">Status</th>
                          <th className="py-2">Delivery</th>
                          <th className="py-2">Action</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-[#262626]">
                        {filteredCommands.map((command) => (
                          <tr key={command.id}>
                            <td className="py-2.5 font-mono text-[11px] text-[#9CA3AF]">
                              {new Date(command.requested_at).toLocaleString()}
                            </td>
                            <td className="py-2.5">{deviceLabel(command.device_id)}</td>
                            <td className="py-2.5 font-mono text-[11px] text-[#B6FF55]">
                              {command.command}
                            </td>
                            <td className="max-w-[220px] py-2.5 text-[11px] text-[#D1D5DB]">
                              {command.reason || "—"}
                            </td>
                            <td className="py-2.5">
                              <span
                                className={`rounded-full px-2 py-0.5 text-[10px] font-medium ${commandStatusClass(
                                  command.status
                                )}`}
                              >
                                {command.status}
                              </span>
                            </td>
                            <td className="py-2.5 text-[11px] text-[#9CA3AF]">
                              {command.acknowledged_at
                                ? `Ack ${new Date(command.acknowledged_at).toLocaleTimeString()}`
                                : command.delivered_at
                                  ? `Delivered ${new Date(command.delivered_at).toLocaleTimeString()}`
                                  : command.expires_at
                                    ? `Expires ${new Date(command.expires_at).toLocaleTimeString()}`
                                    : "—"}
                            </td>
                            <td className="py-2.5">
                              {(command.status === "pending" || command.status === "delivered") && (
                                <button
                                  onClick={() => cancelGuardCommand(command.id)}
                                  className="rounded-lg border border-red-500/40 bg-red-500/10 px-2 py-1 text-[10px] font-medium text-red-400 hover:bg-red-500/20"
                                >
                                  Cancel
                                </button>
                              )}
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                )}
              </div>
            </div>

            <div className="rounded-2xl border border-[#262626] bg-[#171717] p-5">
              <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
                <div>
                  <h2 className="text-sm font-semibold">Guard Event Timeline</h2>
                  <p className="text-xs text-[#9CA3AF]">
                    Trigger, reply, SIM, lock and degraded-lockdown telemetry from device outboxes.
                  </p>
                </div>
                <select
                  value={guardDeviceFilter}
                  onChange={(e) => setGuardDeviceFilter(e.target.value)}
                  className="rounded-xl border border-[#262626] bg-[#111111] px-3 py-2 text-xs"
                >
                  <option value="all">All devices</option>
                  {guardDevices.map((device) => (
                    <option key={device.id} value={device.id}>
                      {device.label}
                    </option>
                  ))}
                </select>
              </div>
              {filteredGuardEvents.length === 0 ? (
                <p className="text-xs text-[#9CA3AF]">No Guard events synced yet.</p>
              ) : (
                <div className="space-y-2">
                  {filteredGuardEvents.map((event) => (
                    <div
                      key={event.id}
                      className="flex flex-wrap items-start justify-between gap-3 rounded-xl bg-[#111111] px-4 py-3"
                    >
                      <div className="flex items-start gap-3">
                        <span
                          className={`mt-1 h-2 w-2 rounded-full ${
                            event.severity === "critical"
                              ? "bg-red-400"
                              : event.severity === "warning"
                                ? "bg-amber-400"
                                : "bg-[#B6FF55]"
                          }`}
                        />
                        <div>
                          <p className="text-xs font-medium text-[#F5F7F2]">
                            <span className="font-mono text-[#B6FF55]">{event.event_type}</span>
                            <span className="ml-2 text-[#9CA3AF]">{event.source || "guard"}</span>
                          </p>
                          <p className="mt-0.5 text-xs text-[#D1D5DB]">{event.note}</p>
                          {(event.latitude != null || event.incident_id) && (
                            <p className="mt-1 font-mono text-[10px] text-[#6B7280]">
                              {event.incident_id ? `incident ${event.incident_id.slice(0, 8)} ` : ""}
                              {event.latitude != null && event.longitude != null
                                ? `${event.latitude.toFixed(4)}, ${event.longitude.toFixed(4)}`
                                : ""}
                            </p>
                          )}
                        </div>
                      </div>
                      <span className="font-mono text-[10px] text-[#6B7280]">
                        {new Date(event.occurred_at).toLocaleString()}
                      </span>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        )}

        {tab === "live" && (
          <div className="space-y-6">
            <div className="flex flex-wrap items-center justify-between gap-3 rounded-2xl border border-[#262626] bg-[#171717] p-4">
              <div>
                <h2 className="text-sm font-semibold">Guard Live Map</h2>
                <p className="text-xs text-[#9CA3AF]">
                  Latest location only • OpenStreetMap tiles • refreshes every 12s while visible
                </p>
              </div>
              <button
                onClick={refreshLiveMap}
                className="flex items-center gap-2 rounded-xl border border-[#262626] bg-[#111111] px-3 py-1.5 text-xs hover:border-[#B6FF55]/50"
              >
                <RefreshCw className="h-3.5 w-3.5" /> Refresh map
              </button>
            </div>

            <LiveGuardMap
              devices={liveMap?.devices ?? []}
              emergencies={emergencies}
              onOpenCaseFile={openCaseFile}
            />

            <div className="rounded-2xl border border-[#262626] bg-[#171717] p-5">
              <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h2 className="text-sm font-semibold">Active Emergencies</h2>
                  <p className="text-xs text-[#9CA3AF]">
                    Guard incidents triggered in the last 30 minutes with a linked device event.
                  </p>
                </div>
                <span className="rounded-full bg-red-500/15 px-2.5 py-0.5 text-[11px] font-semibold text-red-400">
                  {emergencies.length} active
                </span>
              </div>
              {emergencies.length === 0 ? (
                <p className="text-xs text-[#9CA3AF]">No active Guard emergencies.</p>
              ) : (
                <div className="grid gap-3 md:grid-cols-2">
                  {emergencies.map((emergency) => (
                    <div
                      key={emergency.incident_id}
                      className="rounded-xl border border-red-500/30 bg-red-500/5 p-4"
                    >
                      <div className="flex flex-wrap items-start justify-between gap-2">
                        <div>
                          <p className="text-sm font-semibold text-[#F5F7F2]">
                            {emergency.title}
                          </p>
                          <p className="text-[11px] text-[#9CA3AF]">
                            {emergency.device_label || deviceLabel(emergency.device_id)} •{" "}
                            {emergency.category.replace(/_/g, " ")} •{" "}
                            {new Date(emergency.occurred_at).toLocaleTimeString()}
                          </p>
                        </div>
                        <span
                          className={`rounded-full px-2 py-0.5 text-[10px] font-medium ${caseFileStatusClass(
                            emergency.case_file_status
                          )}`}
                        >
                          {emergency.case_file_status.replace(/_/g, " ")}
                        </span>
                      </div>
                      <p className="mt-2 text-xs text-[#D1D5DB]">{emergency.note}</p>
                      <button
                        onClick={() => openCaseFile(emergency.incident_id)}
                        className="mt-3 flex items-center gap-1.5 rounded-lg border border-[#B6FF55]/40 bg-[#B6FF55]/10 px-2.5 py-1 text-[11px] font-medium text-[#B6FF55] hover:bg-[#B6FF55]/20"
                      >
                        <FileText className="h-3 w-3" /> Open case file
                      </button>
                    </div>
                  ))}
                </div>
              )}
            </div>
          </div>
        )}

        {tab === "casefiles" && (
          <div className="grid gap-6 lg:grid-cols-3">
            <div className="space-y-3 lg:col-span-1">
              <div className="flex flex-wrap items-center justify-between gap-2 rounded-2xl border border-[#262626] bg-[#171717] p-3">
                <h2 className="text-sm font-semibold">Case files</h2>
                <select
                  value={caseFileStatusFilter}
                  onChange={(e) => setCaseFileStatusFilter(e.target.value)}
                  className="rounded-lg border border-[#262626] bg-[#111111] px-2 py-1 text-[11px]"
                >
                  <option value="all">All incidents</option>
                  <option value="active">Active</option>
                  <option value="under_review">Under review</option>
                  <option value="additional_info_requested">Info requested</option>
                  <option value="approved">Approved</option>
                  <option value="closed">Closed</option>
                </select>
              </div>
              {filteredCaseFiles.length === 0 ? (
                <div className="rounded-2xl border border-[#262626] bg-[#171717] p-6 text-center text-xs text-[#9CA3AF]">
                  No case files yet. A draft is generated on the device at trigger time and
                  synced on reconnection.
                </div>
              ) : (
                filteredCaseFiles.map((file) => (
                  <button
                    key={file.id}
                    onClick={() => openCaseFile(file.incident_id)}
                    className={`w-full rounded-2xl border p-4 text-left transition ${
                      selectedCaseFile?.incident_id === file.incident_id
                        ? "border-[#B6FF55] bg-[#1E2D0F]/40"
                        : "border-[#262626] bg-[#171717] hover:border-[#3A3A3A]"
                    }`}
                  >
                    <div className="flex flex-wrap items-start justify-between gap-2">
                      <span className="text-sm font-semibold text-[#F5F7F2]">
                        {file.incident_title}
                      </span>
                      <span
                        className={`rounded-full px-2 py-0.5 text-[10px] font-medium ${caseFileStatusClass(
                          file.case_file_status
                        )}`}
                      >
                        {file.case_file_status.replace(/_/g, " ")}
                      </span>
                    </div>
                    <p className="mt-1 text-[11px] text-[#9CA3AF]">
                      {file.category.replace(/_/g, " ")} • {file.incident_status.replace(/_/g, " ")} • v
                      {file.version} • {file.source}
                    </p>
                    <p className="mt-1 text-[11px] text-[#D1D5DB]">
                      {file.owner_name || file.owner_email || "Unknown owner"} •{" "}
                      {new Date(file.created_at).toLocaleString()}
                    </p>
                    {file.missing_information.length > 0 && (
                      <p className="mt-1 text-[10px] text-amber-400">
                        Missing: {file.missing_information.slice(0, 3).join(", ")}
                        {file.missing_information.length > 3 ? "…" : ""}
                      </p>
                    )}
                  </button>
                ))
              )}
            </div>

            <div className="rounded-2xl border border-[#262626] bg-[#171717] p-5 lg:col-span-2">
              {caseFileLoading ? (
                <div className="flex items-center gap-2 text-xs text-[#9CA3AF]">
                  <RefreshCw className="h-4 w-4 animate-spin text-[#B6FF55]" /> Loading case file...
                </div>
              ) : caseFileError ? (
                <p className="rounded-lg bg-red-500/10 p-3 text-xs text-red-400">{caseFileError}</p>
              ) : !selectedCaseFile ? (
                <p className="text-xs text-[#9CA3AF]">
                  Select a case file from the list, live map, or incident review panel.
                </p>
              ) : (
                <div className="space-y-4">
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <h2 className="text-base font-semibold">{selectedCaseFile.title}</h2>
                      <p className="text-xs text-[#9CA3AF]">
                        {selectedCaseFile.category.replace(/_/g, " ")} • incident{" "}
                        {selectedCaseFile.incident_id.slice(0, 8)} •{" "}
                        {selectedCaseFile.owner.name || selectedCaseFile.owner.email}
                      </p>
                    </div>
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="rounded-full bg-[#262626] px-2.5 py-0.5 text-[10px] text-[#D1D5DB]">
                        {selectedCaseFile.status.replace(/_/g, " ")}
                      </span>
                      <span
                        className={`rounded-full px-2.5 py-0.5 text-[10px] font-medium ${caseFileStatusClass(
                          selectedCaseFile.case_file_status
                        )}`}
                      >
                        {selectedCaseFile.case_file_status.replace(/_/g, " ")}
                      </span>
                      <button
                        onClick={() => downloadCaseFilePdf(selectedCaseFile)}
                        disabled={!selectedCaseFile.draft_text}
                        className="flex items-center gap-1.5 rounded-lg border border-[#B6FF55]/40 bg-[#B6FF55]/10 px-3 py-1.5 text-[11px] font-medium text-[#B6FF55] hover:bg-[#B6FF55]/20 disabled:cursor-not-allowed disabled:opacity-40"
                      >
                        <Download className="h-3.5 w-3.5" /> Download PDF
                      </button>
                      {isAdmin && (
                        <button
                          onClick={() => regenerateCaseFile(selectedCaseFile.incident_id)}
                          className="flex items-center gap-1.5 rounded-lg border border-[#60A5FA]/40 bg-[#60A5FA]/10 px-3 py-1.5 text-[11px] font-medium text-[#60A5FA] hover:bg-[#60A5FA]/20"
                        >
                          <RefreshCw className="h-3.5 w-3.5" /> Regenerate AI
                        </button>
                      )}
                    </div>
                  </div>

                  {caseFileNotice && (
                    <p className="rounded-lg bg-[#B6FF55]/10 p-3 text-xs text-[#B6FF55]">
                      {caseFileNotice}
                    </p>
                  )}

                  <p className="rounded-xl border border-amber-500/30 bg-amber-500/10 p-3 text-[11px] font-semibold text-amber-300">
                    {selectedCaseFile.disclaimer}
                  </p>

                  {selectedCaseFile.case_file_status === "pending" && (
                    <p className="rounded-xl border border-[#262626] bg-[#111111] p-3 text-xs text-[#9CA3AF]">
                      Case file pending: the draft is generated on the device at trigger time and
                      synced when connectivity returns.
                    </p>
                  )}

                  <div className="grid gap-2 text-xs sm:grid-cols-2">
                    <div className="rounded-xl bg-[#111111] p-3">
                      <span className="text-[#9CA3AF]">Occurred</span>
                      <p className="mt-0.5 text-[#F5F7F2]">
                        {caseFilePayload.occurred_at
                          ? new Date(caseFilePayload.occurred_at).toLocaleString()
                          : "Not provided"}
                      </p>
                    </div>
                    <div className="rounded-xl bg-[#111111] p-3">
                      <span className="text-[#9CA3AF]">Location</span>
                      <p className="mt-0.5 text-[#F5F7F2]">
                        {caseFilePayload.location || "Not provided"}
                        {caseFilePayload.location_accuracy_meters != null
                          ? ` (±${Math.round(caseFilePayload.location_accuracy_meters)}m)`
                          : ""}
                      </p>
                    </div>
                    <div className="rounded-xl bg-[#111111] p-3">
                      <span className="text-[#9CA3AF]">Device</span>
                      <p className="mt-0.5 text-[#F5F7F2]">
                        {caseFilePayload.device_description || "Not provided"}
                      </p>
                    </div>
                    <div className="rounded-xl bg-[#111111] p-3">
                      <span className="text-[#9CA3AF]">IMEI (masked)</span>
                      <p className="mt-0.5 font-mono text-[#F5F7F2]">
                        {caseFilePayload.imei_masked || "Not provided"}
                      </p>
                    </div>
                    <div className="rounded-xl bg-[#111111] p-3">
                      <span className="text-[#9CA3AF]">Coordinates</span>
                      {selectedCaseFile.coordinates ? (
                        <p className="mt-0.5 font-mono text-[#F5F7F2]">
                          {selectedCaseFile.coordinates.latitude.toFixed(5)},{" "}
                          {selectedCaseFile.coordinates.longitude.toFixed(5)}
                          <a
                            href={`https://www.openstreetmap.org/?mlat=${selectedCaseFile.coordinates.latitude}&mlon=${selectedCaseFile.coordinates.longitude}#map=16/${selectedCaseFile.coordinates.latitude}/${selectedCaseFile.coordinates.longitude}`}
                            target="_blank"
                            rel="noreferrer"
                            className="ml-2 text-[#B6FF55] underline"
                          >
                            map
                          </a>
                        </p>
                      ) : (
                        <p className="mt-0.5 text-[#9CA3AF]">
                          {caseFilePayload.coordinates_available
                            ? "Available to authorized admins only"
                            : "Not provided"}
                        </p>
                      )}
                    </div>
                    <div className="rounded-xl bg-[#111111] p-3">
                      <span className="text-[#9CA3AF]">Draft source</span>
                      <p className="mt-0.5 text-[#F5F7F2]">
                        {selectedCaseFile.draft_source || "pending"} • v
                        {selectedCaseFile.draft_version ?? "?"}
                        {selectedCaseFile.draft_created_at
                          ? ` • ${new Date(selectedCaseFile.draft_created_at).toLocaleString()}`
                          : ""}
                      </p>
                    </div>
                  </div>

                  <div>
                    <h3 className="mb-2 text-xs font-semibold text-[#F5F7F2]">
                      Missing information
                    </h3>
                    {selectedCaseFile.missing_information.length === 0 ? (
                      <p className="text-xs text-[#9CA3AF]">
                        Core fields present; verify NID and purchase invoice before filing.
                      </p>
                    ) : (
                      <div className="flex flex-wrap gap-2">
                        {selectedCaseFile.missing_information.map((item) => (
                          <span
                            key={item}
                            className="rounded-full bg-amber-500/10 px-2.5 py-1 text-[11px] text-amber-300"
                          >
                            {item}
                          </span>
                        ))}
                      </div>
                    )}
                  </div>

                  {(caseFilePayload.actions_completed?.length ?? 0) > 0 && (
                    <div>
                      <h3 className="mb-2 text-xs font-semibold text-[#F5F7F2]">
                        Protection actions completed
                      </h3>
                      <ul className="space-y-1 text-xs text-[#D1D5DB]">
                        {caseFilePayload.actions_completed?.map((action) => (
                          <li key={action}>• {action}</li>
                        ))}
                      </ul>
                    </div>
                  )}

                  <div>
                    <h3 className="mb-2 text-xs font-semibold text-[#F5F7F2]">
                      Timeline ({selectedCaseFile.timeline.length})
                    </h3>
                    {selectedCaseFile.timeline.length === 0 ? (
                      <p className="text-xs text-[#9CA3AF]">No timeline events recorded.</p>
                    ) : (
                      <div className="max-h-64 space-y-2 overflow-y-auto">
                        {selectedCaseFile.timeline.map((entry, index) => (
                          <div
                            key={`${entry.timestamp}-${index}`}
                            className="rounded-xl bg-[#111111] px-3 py-2"
                          >
                            <p className="text-[11px] font-medium text-[#F5F7F2]">
                              <span className="font-mono text-[#B6FF55]">{entry.event_type}</span>
                              <span className="ml-2 text-[#9CA3AF]">{entry.actor_role}</span>
                            </p>
                            <p className="text-xs text-[#D1D5DB]">{entry.note}</p>
                            <p className="mt-0.5 font-mono text-[10px] text-[#6B7280]">
                              {new Date(entry.timestamp).toLocaleString()}
                            </p>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>

                  <div>
                    <h3 className="mb-2 text-xs font-semibold text-[#F5F7F2]">Full draft</h3>
                    <pre className="max-h-96 overflow-y-auto whitespace-pre-wrap rounded-xl bg-[#111111] p-4 text-[11px] leading-relaxed text-[#D1D5DB]">
                      {selectedCaseFile.draft_text ||
                        "No draft text is available yet. The on-device draft will appear after the next sync."}
                    </pre>
                  </div>
                </div>
              )}
            </div>
          </div>
        )}

        {tab === "audit" && (
          <div className="rounded-2xl border border-[#262626] bg-[#171717] p-5">
            <div className="space-y-2 text-xs">
              {auditLogs.map((log) => (
                <div
                  key={log.id}
                  className="flex flex-wrap items-center justify-between gap-2 rounded-xl bg-[#111111] px-4 py-3"
                >
                  <div>
                    <span className="font-mono font-semibold text-[#B6FF55]">{log.action}</span>
                    <span className="ml-2 text-[#9CA3AF]">
                      by {log.actor_role} ({log.resource_type})
                    </span>
                  </div>
                  <span className="font-mono text-[11px] text-[#9CA3AF]">{log.created_at}</span>
                </div>
              ))}
            </div>
          </div>
        )}
      </main>

      {commandConfirmOpen && (
        <div className="fixed inset-0 z-[1000] flex items-center justify-center bg-black/70 p-4">
          <div className="w-full max-w-md rounded-2xl border border-[#262626] bg-[#171717] p-6 shadow-2xl">
            <div className="mb-4 flex items-center justify-between">
              <h2 className="text-sm font-semibold">Confirm Guard command</h2>
              <button
                onClick={() => setCommandConfirmOpen(false)}
                className="rounded-lg p-1 text-[#9CA3AF] hover:bg-[#262626] hover:text-[#F5F7F2]"
                aria-label="Close"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
            <div className="space-y-2 text-xs">
              <div className="flex justify-between rounded-xl bg-[#111111] p-3">
                <span className="text-[#9CA3AF]">Device</span>
                <span className="font-medium text-[#F5F7F2]">
                  {deviceLabel(commandDeviceId)}
                </span>
              </div>
              <div className="flex justify-between rounded-xl bg-[#111111] p-3">
                <span className="text-[#9CA3AF]">Command</span>
                <span className="font-mono text-[#B6FF55]">{commandType}</span>
              </div>
              <div className="flex justify-between rounded-xl bg-[#111111] p-3">
                <span className="text-[#9CA3AF]">Expires in</span>
                <span className="font-medium text-[#F5F7F2]">{commandExpiry} minutes</span>
              </div>
              <div className="rounded-xl bg-[#111111] p-3">
                <span className="text-[#9CA3AF]">Reason</span>
                <p className="mt-1 text-[#F5F7F2]">{commandReason.trim()}</p>
              </div>
            </div>
            <p className="mt-4 rounded-xl border border-amber-500/30 bg-amber-500/10 p-3 text-[11px] text-amber-300">
              This command is queued until the next device telemetry sync (up to 15 minutes).
              The command, reason, and your role are recorded in the audit log.
            </p>
            <div className="mt-5 flex justify-end gap-2">
              <button
                onClick={() => setCommandConfirmOpen(false)}
                className="rounded-xl border border-[#262626] px-4 py-2 text-xs text-[#9CA3AF] hover:border-[#3A3A3A] hover:text-[#F5F7F2]"
              >
                Cancel
              </button>
              <button
                onClick={submitGuardCommand}
                disabled={commandBusy}
                className="flex items-center gap-2 rounded-xl bg-[#B6FF55] px-4 py-2 text-xs font-semibold text-[#050505] hover:brightness-105 disabled:opacity-50"
              >
                <Send className="h-3.5 w-3.5" />
                {commandBusy ? "Queueing..." : "Confirm & queue"}
              </button>
            </div>
          </div>
        </div>
      )}
    </div>
  );
}
