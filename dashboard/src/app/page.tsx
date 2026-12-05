"use client";

import React, { useCallback, useEffect, useState } from "react";
import {
  Activity,
  BookOpen,
  BrainCircuit,
  CheckCircle2,
  Copy,
  Cpu,
  Download,
  ExternalLink,
  FileText,
  FileWarning,
  Lock,
  LogOut,
  Map,
  RefreshCw,
  ScrollText,
  Search,
  Send,
  Shield,
  Smartphone,
  Sparkles,
  Trash2,
  Users,
  X,
} from "lucide-react";
import {
  AdminGuardDevice,
  AdminGuardEvent,
  AdminIncident,
  AdminUser,
  AIAssessment,
  AIMonitoring,
  apiFetch,
  AuditLogEntry,
  AuthTokenResponse,
  CaseFileDetail,
  CaseFileListItem,
  DashboardResponse,
  GuardCommand,
  GuardCommandCreateResponse,
  KnowledgeDoc,
  LiveMapResponse,
  REFRESH_STORAGE_KEY,
  TOKEN_STORAGE_KEY,
} from "@/lib/api";
import AiCopilot from "@/components/AiCopilot";
import CommandCenter from "@/components/CommandCenter";
import CommandPalette from "@/components/CommandPalette";
import DeviceLogs from "@/components/DeviceLogs";
import EmergencyMode from "@/components/EmergencyMode";
import IncidentAgentDossier from "@/components/IncidentAgentDossier";
import LiveGuardMap from "@/components/LiveGuardMap";
import OverviewDashboard from "@/components/OverviewDashboard";
import { downloadCaseFilePdf } from "@/lib/pdf";
import type { TabId } from "@/lib/navigation";

export const dynamic = "force-dynamic";

const REVIEW_TRANSITIONS: Record<string, string[]> = {
  submitted_for_review: ["under_review", "additional_info_requested", "closed"],
  under_review: ["additional_info_requested", "approved", "closed"],
  additional_info_requested: ["under_review", "closed"],
  approved: ["closed"],
  closed: [],
};

const REVIEW_DECISION_LABELS: Record<string, string> = {
  under_review: "Mark Under Review",
  additional_info_requested: "Request Additional Info",
  approved: "Approve Internal Draft",
  closed: "Close Internal Review",
};

function allowedReviewDecisions(status: string): string[] {
  return REVIEW_TRANSITIONS[status] ?? [];
}

function defaultReviewDecision(status: string): string {
  if (status === "under_review") return "approved";
  return allowedReviewDecisions(status)[0] ?? "";
}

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
  const [paletteOpen, setPaletteOpen] = useState<boolean>(false);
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
  const [guardDeviceActionBusy, setGuardDeviceActionBusy] = useState<string>("");
  const [guardDeviceNotice, setGuardDeviceNotice] = useState<string>("");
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

  const [aiAssessment, setAiAssessment] = useState<AIAssessment | null>(null);
  const [aiAssessmentBusy, setAiAssessmentBusy] = useState<boolean>(false);
  const [aiAssessmentError, setAiAssessmentError] = useState<string>("");
  const [aiSummaryBusy, setAiSummaryBusy] = useState<boolean>(false);
  const [aiSummaryNotice, setAiSummaryNotice] = useState<string>("");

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
  const [reviewBusy, setReviewBusy] = useState<boolean>(false);

  const [newDocId, setNewDocId] = useState("");
  const [newDocTitle, setNewDocTitle] = useState("");
  const [newDocPublisher, setNewDocPublisher] = useState("");
  const [newDocUrl, setNewDocUrl] = useState("");
  const [newDocContent, setNewDocContent] = useState("");

  useEffect(() => {
    const saved = window.sessionStorage.getItem(TOKEN_STORAGE_KEY);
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
        const res = await apiFetch<AuthTokenResponse>("/auth/login", {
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
        window.sessionStorage.setItem(TOKEN_STORAGE_KEY, res.access_token);
        window.sessionStorage.setItem(REFRESH_STORAGE_KEY, res.refresh_token);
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

  useEffect(() => {
    const onTokenRefreshed = (event: Event) => {
      const detail = (event as CustomEvent<AuthTokenResponse>).detail;
      if (detail?.access_token) setToken(detail.access_token);
      if (detail?.role) setRole(detail.role);
    };
    window.addEventListener("guardian:token-refreshed", onTokenRefreshed);
    return () => window.removeEventListener("guardian:token-refreshed", onTokenRefreshed);
  }, []);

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
        const [live, guard, inc, files, cmds] = await Promise.all([
          apiFetch<LiveMapResponse>("/admin/guard/live-map", {}, token),
          apiFetch<AdminGuardDevice[]>("/admin/guard/devices", {}, token),
          apiFetch<AdminIncident[]>("/admin/incidents", {}, token),
          apiFetch<CaseFileListItem[]>("/admin/case-files?limit=200", {}, token),
          apiFetch<GuardCommand[]>("/admin/guard/commands?limit=50", {}, token),
        ]);
        setLiveMap(live);
        setGuardDevices(guard);
        setIncidents(inc);
        setCaseFiles(files);
        setCommands(cmds);
      } catch {
        // Ignore transient polling failures; manual Refresh still reports errors.
      }
    };
    const interval = window.setInterval(poll, 12000);
    return () => window.clearInterval(interval);
  }, [token]);

  async function handleLogin(e: React.FormEvent) {
    e.preventDefault();
    setAuthError("");
    try {
      const res = await apiFetch<AuthTokenResponse>("/auth/login", {
        method: "POST",
        body: JSON.stringify({ email, password }),
      });
      if (res.role !== "admin" && res.role !== "reviewer") {
        setAuthError("Access denied: Reviewer or Admin role is required.");
        return;
      }
      window.sessionStorage.setItem(TOKEN_STORAGE_KEY, res.access_token);
      window.sessionStorage.setItem(REFRESH_STORAGE_KEY, res.refresh_token);
      window.sessionStorage.setItem("guardian_admin_role", res.role);
      setRole(res.role);
      setToken(res.access_token);
    } catch (err) {
      setAuthError(err instanceof Error ? err.message : "Authentication failed");
    }
  }

  function handleLogout() {
    window.sessionStorage.removeItem(TOKEN_STORAGE_KEY);
    window.sessionStorage.removeItem(REFRESH_STORAGE_KEY);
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
    if (!selectedIncident || !reviewNotes.trim() || reviewBusy) return;
    if (!allowedReviewDecisions(selectedIncident.status).includes(reviewDecision)) {
      setError("That review decision is not valid for the current incident status.");
      return;
    }
    setError("");
    setReviewBusy(true);
    try {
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
    } catch (err) {
      setError(err instanceof Error ? err.message : "Review submission failed");
    } finally {
      setReviewBusy(false);
    }
  }

  async function runAiAssessment() {
    if (!selectedIncident) return;
    setAiAssessmentBusy(true);
    setAiAssessmentError("");
    try {
      const res = await apiFetch<AIAssessment>(
        `/ai/assess/${selectedIncident.id}`,
        {},
        token
      );
      setAiAssessment(res);
    } catch (err) {
      setAiAssessmentError(err instanceof Error ? err.message : "AI assessment failed");
    } finally {
      setAiAssessmentBusy(false);
    }
  }

  async function generateAiSummary() {
    if (!selectedIncident) return;
    setAiSummaryBusy(true);
    setAiSummaryNotice("");
    try {
      const res = await apiFetch<{ summary: string; provider_used: string; used_fallback: boolean }>(
        `/ai/summarise?incident_id=${encodeURIComponent(selectedIncident.id)}`,
        { method: "POST" },
        token
      );
      setSelectedIncident((current) =>
        current ? { ...current, ai_summary: res.summary } : current
      );
      setIncidents((current) =>
        current.map((incident) =>
          incident.id === selectedIncident.id
            ? { ...incident, ai_summary: res.summary }
            : incident
        )
      );
      setAiSummaryNotice(
        res.used_fallback
          ? "Summary generated with deterministic fallback."
          : `Summary generated with ${res.provider_used}.`
      );
    } catch (err) {
      setAiSummaryNotice(err instanceof Error ? err.message : "AI summary failed");
    } finally {
      setAiSummaryBusy(false);
    }
  }

  async function toggleDoc(id: string) {
    setError("");
    try {
      await apiFetch(`/admin/knowledge/${id}/toggle`, { method: "POST" }, token);
      await loadAllData(token);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to toggle knowledge document");
    }
  }

  async function reindexDoc(id: string) {
    setError("");
    try {
      await apiFetch(`/admin/knowledge/${id}/reindex`, { method: "POST" }, token);
      await loadAllData(token);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to re-index knowledge document");
    }
  }

  async function addKnowledgeDoc(e: React.FormEvent) {
    e.preventDefault();
    setError("");
    try {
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
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to add knowledge document");
    }
  }

  async function updateUserRole(userId: string, role: "user" | "reviewer" | "admin") {
    setError("");
    try {
      await apiFetch(
        `/admin/users/${userId}/role`,
        { method: "PATCH", body: JSON.stringify({ role }) },
        token
      );
      await loadAllData(token);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to update user role");
    }
  }

  async function deleteGuardDevice(device: AdminGuardDevice) {
    if (!isAdmin || guardDeviceActionBusy) return;
    const label = device.label || device.device_fingerprint.slice(0, 12);
    if (
      !window.confirm(
        `Remove "${label}" and its Guard events/commands from the server? ` +
          "The phone will re-register the next time it sends telemetry."
      )
    ) {
      return;
    }
    setError("");
    setGuardDeviceNotice("");
    setGuardDeviceActionBusy(device.id);
    try {
      await apiFetch(
        `/admin/guard/devices/${device.id}`,
        { method: "DELETE" },
        token
      );
      setGuardDevices((current) => current.filter((item) => item.id !== device.id));
      setGuardEvents((current) => current.filter((item) => item.device_id !== device.id));
      setCommands((current) => current.filter((item) => item.device_id !== device.id));
      setLiveMap((current) =>
        current
          ? {
              ...current,
              devices: current.devices.filter((item) => item.id !== device.id),
            }
          : current
      );
      setCommandDeviceId((current) => (current === device.id ? "" : current));
      setGuardDeviceNotice(`Removed Guard device "${label}".`);
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to delete Guard device");
    } finally {
      setGuardDeviceActionBusy("");
    }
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

  function selectIncident(incident: AdminIncident) {
    setSelectedIncident(incident);
    setAiAssessment(null);
    setAiAssessmentError("");
    setAiSummaryNotice("");
    setReviewDecision(defaultReviewDecision(incident.status));
    setReviewNotes("");
    setTab("incidents");
  }

  function openIncidentById(incidentId: string) {
    const incident = incidents.find((item) => item.id === incidentId);
    if (!incident) {
      setTab("incidents");
      return;
    }
    selectIncident(incident);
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

  async function copyCaseFileText() {
    const text = selectedCaseFile?.draft_text;
    if (!text) {
      setCaseFileError("No draft text available to copy yet.");
      return;
    }
    try {
      await navigator.clipboard.writeText(text);
      setCaseFileNotice("GD draft copied. Paste it into the Online GD form or print it for the Thana.");
    } catch {
      setCaseFileError("Clipboard unavailable. Use Download PDF instead.");
    }
  }

  async function regenerateCaseFile(incidentId: string) {
    setCaseFileError("");
    setCaseFileNotice("");
    try {
      const before =
        selectedCaseFile?.incident_id === incidentId
          ? selectedCaseFile
          : await apiFetch<CaseFileDetail>(
              `/admin/incidents/${incidentId}/case-file`,
              {},
              token
            );
      const beforeVersion = before?.draft_version ?? 0;
      await apiFetch(`/admin/case-files/${incidentId}/regenerate`, { method: "POST" }, token);
      setCaseFileNotice("AI enhancement queued. Checking for the new draft...");

      for (let attempt = 0; attempt < 6; attempt += 1) {
        await new Promise((resolve) => window.setTimeout(resolve, 2000));
        const detail = await apiFetch<CaseFileDetail>(
          `/admin/incidents/${incidentId}/case-file`,
          {},
          token
        );
        if ((detail.draft_version ?? 0) > beforeVersion) {
          setSelectedCaseFile(detail);
          setCaseFileNotice(
            detail.draft_source === "backend_ai"
              ? "AI-enhanced case file is ready."
              : "Case file refreshed with the deterministic fallback."
          );
          await refreshCaseFiles();
          return;
        }
      }

      setCaseFileNotice(
        "AI enhancement is still processing. Use Refresh case file to check again."
      );
      await refreshCaseFiles();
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
        <main className="flex min-h-screen items-center justify-center bg-[#050B12] p-6">
          <div className="flex items-center gap-3 panel px-6 py-5 text-sm text-[#94A3B8]">
            <RefreshCw className="h-4 w-4 animate-spin text-[#34D399]" />
            Opening development console...
          </div>
        </main>
      );
    }
    return (
      <main className="flex min-h-screen items-center justify-center bg-[#050B12] p-6">
        <div className="w-full max-w-md panel p-8 shadow-2xl">
          <div className="mb-6 flex items-center gap-3">
            <div className="flex h-11 w-11 items-center justify-center rounded-xl bg-[#34D399]/15 text-[#34D399]">
              <Shield className="h-6 w-6" />
            </div>
            <div>
              <h1 className="text-xl font-semibold text-[#F8FAFC]">Guardian AI Console</h1>
              <p className="text-xs text-[#94A3B8]">Reviewer & Administration Portal</p>
            </div>
          </div>

          <form onSubmit={handleLogin} className="space-y-4">
            <div>
              <label className="mb-1 block text-xs text-[#94A3B8]">Reviewer / Admin Email</label>
              <input
                type="email"
                value={email}
                onChange={(e) => setEmail(e.target.value)}
                required
                className="field px-4 py-3 text-sm"
              />
            </div>
            <div>
              <label className="mb-1 block text-xs text-[#94A3B8]">Password</label>
              <input
                type="password"
                value={password}
                onChange={(e) => setPassword(e.target.value)}
                required
                placeholder="Enter reviewer password"
                className="field px-4 py-3 text-sm"
              />
            </div>
            {authError && (
              <p className="rounded-lg bg-red-500/10 p-3 text-xs text-red-400">{authError}</p>
            )}
            <button
              type="submit"
              className="btn-primary w-full py-3 text-sm"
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
      ? "bg-[#34D399]/15 text-[#34D399]"
      : status === "pending" || status === "delivered"
        ? "bg-amber-500/15 text-amber-300"
        : status === "failed" || status === "expired"
          ? "bg-red-500/15 text-red-400"
          : "bg-white/[0.06] text-[#94A3B8]";
  const caseFileStatusClass = (status: string) =>
    status === "ai_enhanced"
      ? "bg-[#34D399]/15 text-[#34D399]"
      : status === "on_device_draft" || status === "manual_draft"
        ? "bg-amber-500/15 text-amber-300"
        : "bg-white/[0.06] text-[#94A3B8]";

  const navItems: Array<{ id: TabId; label: string; icon: React.ReactNode }> = [
    { id: "overview", label: "Overview", icon: <Activity className="h-4 w-4" /> },
    { id: "command", label: "AI Command Center", icon: <BrainCircuit className="h-4 w-4" /> },
    { id: "incidents", label: "Incident Review", icon: <FileWarning className="h-4 w-4" /> },
    { id: "guard", label: "Guard Devices", icon: <Smartphone className="h-4 w-4" /> },
    { id: "live", label: "Live Map", icon: <Map className="h-4 w-4" /> },
    { id: "logs", label: "Tester Logs", icon: <ScrollText className="h-4 w-4" /> },
    { id: "casefiles", label: "Case Files", icon: <FileText className="h-4 w-4" /> },
    { id: "users", label: "Users & Roles", icon: <Users className="h-4 w-4" /> },
    { id: "knowledge", label: "Knowledge Base", icon: <BookOpen className="h-4 w-4" /> },
    { id: "monitoring", label: "AI & ML Monitor", icon: <Cpu className="h-4 w-4" /> },
    { id: "audit", label: "Audit Logs", icon: <Lock className="h-4 w-4" /> },
  ];
  const primaryNav = navItems.slice(0, 6);
  const systemNav = navItems.slice(6);

  return (
    <div className="app-shell relative flex min-h-screen overflow-hidden bg-[#050B12] text-[#F8FAFC]">
      <div className="ambient-grid pointer-events-none absolute inset-0" />
      <div className="pointer-events-none absolute -left-32 top-[-10%] h-[28rem] w-[28rem] rounded-full bg-[#34D399]/[0.07] blur-[120px]" />
      <div className="pointer-events-none absolute right-[-12%] top-1/3 h-[26rem] w-[26rem] rounded-full bg-[#22D3EE]/[0.06] blur-[120px]" />

      <aside className="sidebar-panel relative z-10 hidden w-64 flex-col p-5 md:fixed md:inset-y-0 md:left-0 md:z-30 md:flex md:h-screen md:overflow-y-auto">
        <div className="mb-7 flex items-center gap-3">
          <div className="flex h-10 w-10 items-center justify-center rounded-xl bg-gradient-to-br from-[#34D399] to-[#22D3EE] text-[#04110D] shadow-[0_0_28px_rgba(52,211,153,0.3)]">
            <Shield className="h-5 w-5" />
          </div>
          <div>
            <p className="text-sm font-bold tracking-tight">Guardian AI</p>
            <p className="text-[10px] uppercase tracking-[0.16em] text-[#64748B]">Command center</p>
          </div>
        </div>

        <nav className="flex-1 space-y-5">
          <div>
            <p className="mb-2 px-3.5 text-[9px] font-semibold uppercase tracking-[0.18em] text-[#475569]">
              Operations
            </p>
            <div className="space-y-1">
              {primaryNav.map((item) => (
                <button
                  key={item.id}
                  onClick={() => setTab(item.id)}
                  className={`group relative flex w-full items-center gap-3 rounded-xl px-3.5 py-2.5 text-sm transition ${
                    tab === item.id
                      ? "bg-gradient-to-r from-[#34D399]/[0.16] to-transparent font-semibold text-[#34D399]"
                      : "text-[#94A3B8] hover:bg-white/[0.04] hover:text-[#F8FAFC]"
                  }`}
                >
                  {tab === item.id && (
                    <span className="absolute left-0 top-1/2 h-5 w-0.5 -translate-y-1/2 rounded-full bg-[#34D399]" />
                  )}
                  {item.icon}
                  {item.label}
                </button>
              ))}
            </div>
          </div>
          <div>
            <p className="mb-2 px-3.5 text-[9px] font-semibold uppercase tracking-[0.18em] text-[#475569]">
              Governance
            </p>
            <div className="space-y-1">
              {systemNav.map((item) => (
                <button
                  key={item.id}
                  onClick={() => setTab(item.id)}
                  className={`group relative flex w-full items-center gap-3 rounded-xl px-3.5 py-2.5 text-sm transition ${
                    tab === item.id
                      ? "bg-gradient-to-r from-[#34D399]/[0.16] to-transparent font-semibold text-[#34D399]"
                      : "text-[#94A3B8] hover:bg-white/[0.04] hover:text-[#F8FAFC]"
                  }`}
                >
                  {tab === item.id && (
                    <span className="absolute left-0 top-1/2 h-5 w-0.5 -translate-y-1/2 rounded-full bg-[#34D399]" />
                  )}
                  {item.icon}
                  {item.label}
                </button>
              ))}
            </div>
          </div>
        </nav>

        <div className="mt-4 rounded-xl border border-white/[0.06] bg-white/[0.02] p-3">
          <div className="flex items-center gap-2 text-[11px] text-[#94A3B8]">
            <span className="relative flex h-2 w-2">
              <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-[#34D399] opacity-50" />
              <span className="relative inline-flex h-2 w-2 rounded-full bg-[#34D399]" />
            </span>
            Live sync every 12s
          </div>
          <p className="mt-1.5 text-[10px] text-[#475569]">
            Signed in as {role || "reviewer"}
          </p>
        </div>

        <button
          onClick={handleLogout}
          className="mt-3 flex items-center gap-2 rounded-xl border border-white/[0.06] px-3.5 py-2.5 text-xs text-[#94A3B8] transition hover:border-red-500/40 hover:text-red-400"
        >
          <LogOut className="h-4 w-4" /> Sign Out
        </button>
      </aside>

      <main className="relative z-10 flex-1 p-5 md:py-8 md:pl-72 md:pr-8">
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
        <header className="mb-6 flex flex-wrap items-end justify-between gap-4">
          <div>
            <div className="mb-1.5 flex items-center gap-2 text-[10px] font-semibold uppercase tracking-[0.18em] text-[#64748B]">
              <span className="h-1.5 w-1.5 rounded-full bg-[#34D399] shadow-[0_0_8px_rgba(52,211,153,0.8)]" />
              Guardian command center
            </div>
            <h1 className="text-2xl font-bold tracking-tight text-[#F8FAFC]">
              {navItems.find((n) => n.id === tab)?.label}
            </h1>
            <p className="mt-0.5 text-xs text-[#64748B]">Live operations • Internal review only</p>
          </div>
          <div className="flex items-center gap-2">
            <span className="hidden items-center gap-2 rounded-xl border border-[#34D399]/20 bg-[#34D399]/[0.06] px-3 py-2 text-[11px] text-[#A7F3D0] sm:flex">
              <Sparkles className="h-3 w-3 text-[#34D399]" />
              AI copilot ready
            </span>
            <span className="hidden items-center gap-2 rounded-xl border border-white/[0.06] bg-white/[0.02] px-3 py-2 text-[11px] text-[#94A3B8] sm:flex">
              <span className="h-1.5 w-1.5 rounded-full bg-[#34D399]" />
              {dashboard ? "Backend connected" : "Connecting..."}
            </span>
            <button
              onClick={() => setPaletteOpen(true)}
              className="btn-ghost flex items-center gap-2 px-3 py-2 text-xs font-medium"
              aria-label="Open command palette"
            >
              <Search className="h-3.5 w-3.5" />
              <span className="hidden sm:inline">Search</span>
              <kbd className="hidden rounded border border-white/[0.08] bg-white/[0.04] px-1 py-0.5 text-[9px] text-[#64748B] sm:inline">
                Ctrl K
              </kbd>
            </button>
            <button
              onClick={() => loadAllData(token)}
              disabled={loading}
              className="btn-ghost flex items-center gap-2 px-4 py-2 text-xs font-medium disabled:opacity-60"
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
                tab === item.id ? "bg-[#34D399] font-semibold text-[#04110D]" : "bg-[#0E1626] text-[#94A3B8]"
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
          <OverviewDashboard
            dashboard={dashboard}
            incidents={incidents}
            guardDevices={guardDevices}
            guardEvents={guardEvents}
            monitoring={monitoring}
            caseFiles={caseFiles}
            commands={commands}
            auditLogs={auditLogs}
            activeEmergencies={emergencies.length}
            token={token}
            onNavigate={setTab}
            onOpenCaseFile={openCaseFile}
          />
        )}

        {tab === "command" && (
          <CommandCenter
            incidents={incidents}
            guardDevices={guardDevices}
            guardEvents={guardEvents}
            caseFiles={caseFiles}
            monitoring={monitoring}
            liveMap={liveMap}
            commands={commands}
            token={token}
            onOpenIncident={selectIncident}
            onOpenCaseFile={openCaseFile}
            onNavigate={setTab}
            onRefresh={() => loadAllData(token)}
          />
        )}

        {tab === "incidents" && (
          <div className="space-y-6">
            <div className="grid gap-6 lg:grid-cols-3">
              <div className="space-y-3 lg:col-span-2">
              {incidents.length === 0 ? (
                <div className="panel p-8 text-center text-sm text-[#94A3B8]">
                  No incidents in the database yet.
                </div>
              ) : (
                incidents.map((inc) => (
                  <button
                    key={inc.id}
                    onClick={() => selectIncident(inc)}
                    className={`w-full rounded-2xl border p-4 text-left transition ${
                      selectedIncident?.id === inc.id
                        ? "border-[#34D399] bg-[#34D399]/[0.06]"
                        : "border-white/[0.06] bg-[#0E1626] hover:border-white/[0.12]"
                    }`}
                  >
                    <div className="flex items-center justify-between gap-2">
                      <span className="font-semibold text-[#F8FAFC]">{inc.title}</span>
                      <span className="rounded-full bg-[#34D399]/15 px-2.5 py-0.5 text-[11px] font-medium text-[#34D399]">
                        {inc.status}
                      </span>
                    </div>
                    <p className="mt-1 text-xs text-[#94A3B8]">
                      {inc.category} •{" "}
                      {inc.device_name ||
                        `${inc.device_brand || "Device N/A"} ${inc.device_model || ""}`.trim()}{" "}
                      • IMEI: {inc.imei_masked || "Not provided"}
                    </p>
                    {inc.case_file_status && (
                      <p className="mt-1 text-[11px] text-[#34D399]">
                        GD draft: {inc.case_file_status.replace(/_/g, " ")}
                      </p>
                    )}
                    {inc.missing_fields.length > 0 && (
                      <p className="mt-2 text-[11px] text-amber-400">
                        Missing: {inc.missing_fields.join(", ")}
                      </p>
                    )}
                  </button>
                ))
              )}
            </div>

            <div className="panel p-5">
              {selectedIncident ? (
                <form onSubmit={submitReview} className="space-y-4">
                  <h2 className="text-base font-semibold">Internal Review Decision</h2>
                  <p className="text-xs text-[#94A3B8]">{selectedIncident.title}</p>
                  <button
                    type="button"
                    onClick={() => openCaseFile(selectedIncident.id)}
                    className="flex items-center gap-2 rounded-lg border border-[#34D399]/40 bg-[#34D399]/10 px-3 py-1.5 text-xs font-medium text-[#34D399] hover:bg-[#34D399]/20"
                  >
                    <FileText className="h-3.5 w-3.5" /> Open case file
                  </button>

                  <div className="panel-soft p-3">
                    <div className="flex items-center justify-between gap-2">
                      <span className="flex items-center gap-2 text-xs font-semibold text-[#34D399]">
                        <Sparkles className="h-3.5 w-3.5" /> AI review assist
                      </span>
                      <span className="badge">grounded</span>
                    </div>
                    <div className="mt-2 flex flex-wrap gap-2">
                      <button
                        type="button"
                        onClick={runAiAssessment}
                        disabled={aiAssessmentBusy}
                        className="btn-ghost px-2.5 py-1.5 text-[10px] text-[#22D3EE] disabled:opacity-50"
                      >
                        {aiAssessmentBusy ? "Assessing..." : "Assess readiness"}
                      </button>
                      <button
                        type="button"
                        onClick={generateAiSummary}
                        disabled={aiSummaryBusy}
                        className="btn-ghost px-2.5 py-1.5 text-[10px] text-[#A78BFA] disabled:opacity-50"
                      >
                        {aiSummaryBusy ? "Summarising..." : "Generate summary"}
                      </button>
                    </div>
                    {aiAssessmentError && (
                      <p className="mt-2 text-[10px] text-[#FB7185]">{aiAssessmentError}</p>
                    )}
                    {aiSummaryNotice && (
                      <p className="mt-2 text-[10px] text-[#94A3B8]">{aiSummaryNotice}</p>
                    )}
                    {aiAssessment && (
                      <div className="mt-3 space-y-2">
                        <div className="flex items-center justify-between text-[11px]">
                          <span className="text-[#94A3B8]">GD readiness</span>
                          <span className="font-semibold text-[#F8FAFC]">
                            {aiAssessment.gd_readiness_score}/100
                          </span>
                        </div>
                        <div className="h-1.5 overflow-hidden rounded-full bg-white/[0.06]">
                          <div
                            className="bar-grow h-full rounded-full bg-gradient-to-r from-[#34D399] to-[#22D3EE]"
                            style={{ width: `${aiAssessment.gd_readiness_score}%` }}
                          />
                        </div>
                        {aiAssessment.observed_signals.length > 0 && (
                          <div className="flex flex-wrap gap-1">
                            {aiAssessment.observed_signals.slice(0, 3).map((signal) => (
                              <span
                                key={signal}
                                className="rounded-full bg-[#34D399]/10 px-2 py-0.5 text-[9px] text-[#34D399]"
                              >
                                {signal}
                              </span>
                            ))}
                          </div>
                        )}
                        {aiAssessment.missing_information.length > 0 && (
                          <div>
                            <p className="text-[9px] font-semibold uppercase tracking-[0.12em] text-[#FBBF24]">
                              Missing for filing
                            </p>
                            <ul className="mt-1 space-y-0.5 text-[10px] text-[#CBD5E1]">
                              {aiAssessment.missing_information.slice(0, 3).map((item) => (
                                <li key={item}>• {item}</li>
                              ))}
                            </ul>
                          </div>
                        )}
                        <p className="rounded-lg bg-[#22D3EE]/[0.06] p-2 text-[10px] text-[#A5F3FC]">
                          {aiAssessment.recommended_next_action}
                        </p>
                        <p className="text-[9px] text-[#64748B]">
                          {aiAssessment.uncertainty_notice}
                        </p>
                      </div>
                    )}
                  </div>

                  {selectedIncident.ai_summary && (
                    <div className="rounded-xl bg-[#0B1220] p-3 text-xs text-[#CBD5E1]">
                      <span className="mb-1 block font-semibold text-[#34D399]">AI Summary</span>
                      {selectedIncident.ai_summary}
                    </div>
                  )}
                  <div>
                    <label className="mb-1 block text-xs text-[#94A3B8]">Decision</label>
                    <select
                      value={reviewDecision}
                      onChange={(e) => setReviewDecision(e.target.value)}
                      disabled={allowedReviewDecisions(selectedIncident.status).length === 0}
                      className="w-full rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-2.5 text-sm disabled:opacity-50"
                    >
                      {allowedReviewDecisions(selectedIncident.status).length === 0 ? (
                        <option value="">No further review transitions</option>
                      ) : (
                        allowedReviewDecisions(selectedIncident.status).map((decision) => (
                          <option key={decision} value={decision}>
                            {REVIEW_DECISION_LABELS[decision] ?? decision}
                          </option>
                        ))
                      )}
                    </select>
                  </div>
                  <div>
                    <label className="mb-1 block text-xs text-[#94A3B8]">Reviewer Notes</label>
                    <textarea
                      value={reviewNotes}
                      onChange={(e) => setReviewNotes(e.target.value)}
                      required
                      rows={3}
                      placeholder="Guidance or correction requested..."
                      className="w-full rounded-xl border border-white/[0.06] bg-[#0B1220] p-3 text-sm"
                    />
                  </div>
                  <button
                    type="submit"
                    disabled={
                      reviewBusy ||
                      allowedReviewDecisions(selectedIncident.status).length === 0 ||
                      !reviewNotes.trim()
                    }
                    className="flex w-full items-center justify-center gap-2 rounded-xl bg-[#34D399] py-2.5 text-sm font-semibold text-[#04110D] disabled:cursor-not-allowed disabled:opacity-50"
                  >
                    <CheckCircle2 className="h-4 w-4" />
                    {reviewBusy ? "Saving..." : "Save Review Decision"}
                  </button>
                </form>
              ) : (
                <p className="text-xs text-[#94A3B8]">
                  Select an incident from the queue to inspect AI summary, missing fields, and record a review decision.
                </p>
              )}
              </div>
            </div>
            {selectedIncident && (
              <IncidentAgentDossier
                incidentId={selectedIncident.id}
                token={token}
                onOpenCaseFile={openCaseFile}
              />
            )}
          </div>
        )}

        {tab === "users" && (
          <div className="panel p-5">
            {users.length === 0 ? (
              <p className="text-sm text-[#94A3B8]">Admin role required to view user directory.</p>
            ) : (
              <div className="overflow-x-auto">
                <table className="w-full text-left text-xs">
                  <thead className="border-b border-white/[0.06] text-[#94A3B8]">
                    <tr>
                      <th className="py-2">Name</th>
                      <th className="py-2">Email</th>
                      <th className="py-2">Role</th>
                      <th className="py-2">Language</th>
                      <th className="py-2">Action</th>
                    </tr>
                  </thead>
                  <tbody className="divide-y divide-white/[0.06]">
                    {users.map((u) => (
                      <tr key={u.id}>
                        <td className="py-3 font-medium">{u.full_name}</td>
                        <td className="py-3 text-[#94A3B8]">{u.email}</td>
                        <td className="py-3">
                          <span className="rounded bg-[#202020] px-2 py-0.5 text-[#34D399]">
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
                            className="rounded-lg border border-white/[0.06] bg-[#0B1220] px-2 py-1 text-xs"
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
                  className="flex flex-wrap items-center justify-between gap-3 panel p-4"
                >
                  <div>
                    <p className="text-sm font-semibold">{doc.title}</p>
                    <p className="text-xs text-[#94A3B8]">
                      {doc.publisher} • Verified {doc.last_verified} • {doc.jurisdiction}
                    </p>
                  </div>
                  {isAdmin && (
                    <div className="flex gap-2">
                      <button
                        onClick={() => reindexDoc(doc.id)}
                        className="rounded-lg border border-white/[0.06] bg-[#202020] px-3 py-1.5 text-xs hover:border-[#34D399]"
                      >
                        Re-index
                      </button>
                      <button
                        onClick={() => toggleDoc(doc.id)}
                        className={`rounded-lg px-3 py-1.5 text-xs font-medium ${
                          doc.is_active
                            ? "bg-[#34D399]/15 text-[#34D399]"
                            : "bg-red-500/15 text-red-400"
                        }`}
                      >
                        {doc.is_active ? "Active" : "Disabled"}
                      </button>
                    </div>
                  )}
                </div>
              ))}
            </div>
            {isAdmin ? (
              <form
                onSubmit={addKnowledgeDoc}
                className="space-y-3 panel p-5"
              >
                <h2 className="text-sm font-semibold">Add Verified Source</h2>
                <input
                  value={newDocId}
                  onChange={(e) => setNewDocId(e.target.value)}
                  placeholder="Doc ID (e.g. btrc_notice_08)"
                  required
                  className="w-full rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-2 text-xs"
                />
                <input
                  value={newDocTitle}
                  onChange={(e) => setNewDocTitle(e.target.value)}
                  placeholder="Document Title"
                  required
                  className="w-full rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-2 text-xs"
                />
                <input
                  value={newDocPublisher}
                  onChange={(e) => setNewDocPublisher(e.target.value)}
                  placeholder="Official Publisher"
                  required
                  className="w-full rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-2 text-xs"
                />
                <input
                  value={newDocUrl}
                  onChange={(e) => setNewDocUrl(e.target.value)}
                  placeholder="https://..."
                  required
                  className="w-full rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-2 text-xs"
                />
                <textarea
                  value={newDocContent}
                  onChange={(e) => setNewDocContent(e.target.value)}
                  placeholder="Verified guidance text..."
                  rows={4}
                  required
                  className="w-full rounded-xl border border-white/[0.06] bg-[#0B1220] p-3 text-xs"
                />
                <button
                  type="submit"
                  className="w-full rounded-xl bg-[#34D399] py-2.5 text-xs font-semibold text-[#04110D]"
                >
                  Ingest & Index Document
                </button>
              </form>
            ) : (
              <div className="panel h-fit p-5 text-xs leading-relaxed text-[#94A3B8]">
                Reviewers have read-only access to the verified knowledge base.
                Only admins can add, re-index, or disable sources.
              </div>
            )}
          </div>
        )}

        {tab === "monitoring" && monitoring && (
          <div className="space-y-5">
            <div className="grid gap-4 sm:grid-cols-2 xl:grid-cols-4">
              {[
                { label: "AI requests", value: monitoring.ai_stats.total_requests, tone: "text-[#34D399]" },
                {
                  label: "Fallback rate",
                  value: `${Math.round(
                    (monitoring.ai_stats.fallback_requests /
                      Math.max(1, monitoring.ai_stats.total_requests)) *
                      100
                  )}%`,
                  tone: "text-[#FBBF24]",
                },
                { label: "Avg latency", value: `${monitoring.ai_stats.avg_latency_ms} ms`, tone: "text-[#22D3EE]" },
                { label: "Tokens used", value: monitoring.ai_stats.total_tokens, tone: "text-[#A78BFA]" },
              ].map((kpi) => (
                <div key={kpi.label} className="stat-card p-5">
                  <p className="text-[10px] font-semibold uppercase tracking-[0.16em] text-[#64748B]">
                    {kpi.label}
                  </p>
                  <p className={`mt-2 text-3xl font-semibold ${kpi.tone}`}>{kpi.value}</p>
                </div>
              ))}
            </div>

            <div className="grid gap-5 lg:grid-cols-2">
              <div className="panel p-5">
                <div className="mb-4 flex items-center justify-between gap-2">
                  <h2 className="text-sm font-semibold">LLM providers</h2>
                  <span className="badge">
                    {monitoring.llm_config.groq_configured || monitoring.llm_config.gemini_configured
                      ? "live keys"
                      : "fallback mode"}
                  </span>
                </div>
                <div className="space-y-3 text-xs">
                  {[
                    {
                      name: monitoring.llm_config.primary_provider,
                      model: monitoring.llm_config.groq_model,
                      ready: monitoring.llm_config.groq_configured,
                      role: "Primary",
                    },
                    {
                      name: monitoring.llm_config.fallback_provider,
                      model: monitoring.llm_config.gemini_model,
                      ready: monitoring.llm_config.gemini_configured,
                      role: "Fallback",
                    },
                  ].map((provider) => (
                    <div
                      key={provider.name}
                      className="flex items-center justify-between gap-3 rounded-xl border border-white/[0.06] bg-white/[0.02] p-3"
                    >
                      <div>
                        <p className="font-medium text-[#F8FAFC]">
                          {provider.name}{" "}
                          <span className="text-[10px] text-[#64748B]">({provider.role})</span>
                        </p>
                        <p className="mt-0.5 font-mono text-[10px] text-[#64748B]">{provider.model}</p>
                      </div>
                      <span
                        className={`rounded-full px-2 py-0.5 text-[10px] ${
                          provider.ready
                            ? "bg-[#34D399]/15 text-[#34D399]"
                            : "bg-[#FBBF24]/10 text-[#FBBF24]"
                        }`}
                      >
                        {provider.ready ? "configured" : "no key"}
                      </span>
                    </div>
                  ))}
                </div>
                <div className="mt-4 grid grid-cols-2 gap-2 text-xs">
                  <div className="rounded-xl bg-white/[0.03] p-3">
                    <p className="text-[10px] uppercase tracking-[0.14em] text-[#64748B]">Requests</p>
                    <p className="mt-1 text-lg font-semibold text-[#F8FAFC]">
                      {monitoring.ai_stats.total_requests}
                    </p>
                  </div>
                  <div className="rounded-xl bg-white/[0.03] p-3">
                    <p className="text-[10px] uppercase tracking-[0.14em] text-[#64748B]">Fallbacks</p>
                    <p className="mt-1 text-lg font-semibold text-[#FBBF24]">
                      {monitoring.ai_stats.fallback_requests}
                    </p>
                  </div>
                </div>
              </div>

              <div className="panel p-5">
                <div className="mb-4 flex items-center justify-between gap-2">
                  <h2 className="text-sm font-semibold">ML inference</h2>
                  <span className="badge">{monitoring.ml_stats.models_loaded ? "loaded" : "offline"}</span>
                </div>
                <p className="font-mono text-[11px] text-[#34D399]">
                  {monitoring.ml_stats.model_version}
                </p>
                <div className="mt-4 space-y-2 text-xs">
                  {[
                    ["Activity classifier", monitoring.ml_stats.best_activity_classifier],
                    ["Anomaly detector", monitoring.ml_stats.best_anomaly_detector],
                    ["Logged inferences", monitoring.ml_stats.total_inferences],
                  ].map(([label, value]) => (
                    <div
                      key={String(label)}
                      className="flex items-center justify-between rounded-xl bg-white/[0.03] px-3 py-2"
                    >
                      <span className="text-[#94A3B8]">{label}</span>
                      <span className="font-medium text-[#F8FAFC]">{value}</span>
                    </div>
                  ))}
                </div>
              </div>
            </div>

            <div className="grid gap-5 lg:grid-cols-2">
              <div className="panel p-5">
                <h2 className="mb-3 text-sm font-semibold">Feature breakdown</h2>
                {Object.keys(monitoring.feature_breakdown || {}).length === 0 ? (
                  <p className="text-xs text-[#64748B]">No AI calls recorded yet.</p>
                ) : (
                  <div className="space-y-3">
                    {Object.entries(monitoring.feature_breakdown || {})
                      .sort((a, b) => b[1] - a[1])
                      .slice(0, 8)
                      .map(([feature, count]) => {
                        const max = Math.max(
                          ...Object.values(monitoring.feature_breakdown || {})
                        );
                        return (
                          <div key={feature}>
                            <div className="mb-1 flex justify-between text-[11px]">
                              <span className="text-[#CBD5E1]">{feature.replaceAll("_", " ")}</span>
                              <span className="text-[#94A3B8]">{count}</span>
                            </div>
                            <div className="h-1.5 overflow-hidden rounded-full bg-white/[0.06]">
                              <div
                                className="bar-grow h-full rounded-full bg-gradient-to-r from-[#34D399] to-[#22D3EE]"
                                style={{ width: `${Math.round((count / Math.max(1, max)) * 100)}%` }}
                              />
                            </div>
                          </div>
                        );
                      })}
                  </div>
                )}
              </div>

              <div className="panel p-5">
                <h2 className="mb-3 text-sm font-semibold">Provider breakdown</h2>
                {Object.keys(monitoring.provider_breakdown || {}).length === 0 ? (
                  <p className="text-xs text-[#64748B]">No provider calls recorded yet.</p>
                ) : (
                  <div className="space-y-2">
                    {Object.entries(monitoring.provider_breakdown || {}).map(([provider, count]) => (
                      <div
                        key={provider}
                        className="flex items-center justify-between rounded-xl border border-white/[0.06] bg-white/[0.02] px-3 py-2 text-xs"
                      >
                        <span className="text-[#CBD5E1]">{provider}</span>
                        <span className="rounded-full bg-[#22D3EE]/10 px-2 py-0.5 text-[#22D3EE]">
                          {count}
                        </span>
                      </div>
                    ))}
                  </div>
                )}
              </div>
            </div>

            <div className="panel overflow-hidden">
              <div className="flex items-center justify-between border-b border-white/[0.06] px-5 py-4">
                <h2 className="text-sm font-semibold">Recent AI interactions</h2>
                <span className="text-[10px] text-[#64748B]">latest 20</span>
              </div>
              {(monitoring.recent_interactions || []).length === 0 ? (
                <p className="px-5 py-6 text-xs text-[#64748B]">
                  No AI interactions yet. Use the Copilot or run an incident assessment to generate telemetry.
                </p>
              ) : (
                <div className="overflow-x-auto">
                  <table className="w-full text-left text-xs">
                    <thead className="bg-white/[0.02] text-[10px] uppercase tracking-[0.12em] text-[#64748B]">
                      <tr>
                        <th className="px-4 py-2.5">Feature</th>
                        <th className="px-4 py-2.5">Provider</th>
                        <th className="px-4 py-2.5">Model</th>
                        <th className="px-4 py-2.5">Latency</th>
                        <th className="px-4 py-2.5">Tokens</th>
                        <th className="px-4 py-2.5">Status</th>
                        <th className="px-4 py-2.5">When</th>
                      </tr>
                    </thead>
                    <tbody className="divide-y divide-white/[0.06]">
                      {(monitoring.recent_interactions || []).map((interaction) => (
                        <tr key={interaction.id} className="text-[#CBD5E1]">
                          <td className="px-4 py-2.5 font-medium text-[#F8FAFC]">
                            {interaction.feature.replaceAll("_", " ")}
                          </td>
                          <td className="px-4 py-2.5">{interaction.provider}</td>
                          <td className="px-4 py-2.5 font-mono text-[10px] text-[#64748B]">
                            {interaction.model_name}
                          </td>
                          <td className="px-4 py-2.5">{interaction.latency_ms} ms</td>
                          <td className="px-4 py-2.5">
                            {interaction.prompt_tokens + interaction.completion_tokens}
                          </td>
                          <td className="px-4 py-2.5">
                            <span
                              className={`rounded-full px-2 py-0.5 text-[10px] ${
                                interaction.status === "success"
                                  ? "bg-[#34D399]/15 text-[#34D399]"
                                  : interaction.used_fallback
                                    ? "bg-[#FBBF24]/10 text-[#FBBF24]"
                                    : "bg-[#FB7185]/10 text-[#FDA4AF]"
                              }`}
                            >
                              {interaction.used_fallback ? "fallback" : interaction.status}
                            </span>
                          </td>
                          <td className="px-4 py-2.5 text-[10px] text-[#64748B]">
                            {new Date(interaction.created_at).toLocaleString()}
                          </td>
                        </tr>
                      ))}
                    </tbody>
                  </table>
                </div>
              )}
            </div>
          </div>
        )}

        {tab === "guard" && (
          <div className="space-y-6">
            {guardDeviceNotice && (
              <div className="rounded-xl border border-[#34D399]/30 bg-[#34D399]/10 p-4 text-sm text-[#34D399]">
                {guardDeviceNotice}
              </div>
            )}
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
                <div key={kpi.label} className="panel p-5">
                  <p className="text-xs text-[#94A3B8]">{kpi.label}</p>
                  <p className="mt-2 text-3xl font-bold text-[#34D399]">{kpi.val}</p>
                </div>
              ))}
            </div>

            {guardDevices.length === 0 ? (
              <div className="panel p-8 text-center">
                <p className="text-sm text-[#94A3B8]">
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
                          : "border-white/[0.06] bg-[#0E1626]"
                      }`}
                    >
                      <div className="flex flex-wrap items-start justify-between gap-3">
                        <div>
                          <p className="font-semibold text-[#F8FAFC]">
                            {device.label || `${device.brand || ""} ${device.model || ""}`.trim() || "Android device"}
                          </p>
                          <p className="text-xs text-[#94A3B8]">
                            {device.user_name || device.user_email || device.user_id}
                          </p>
                          <p className="mt-1 font-mono text-[11px] text-[#64748B]">
                            {device.device_fingerprint.slice(0, 18)}...
                          </p>
                        </div>
                        <div className="flex flex-wrap gap-2">
                          <span
                            className={`rounded-full px-2.5 py-0.5 text-[11px] font-medium ${
                              device.online
                                ? "bg-[#34D399]/15 text-[#34D399]"
                                : "bg-white/[0.06] text-[#94A3B8]"
                            }`}
                          >
                            {device.online ? "Online" : "Offline"}
                          </span>
                          {device.armed && (
                            <span className="rounded-full bg-[#34D399]/15 px-2.5 py-0.5 text-[11px] font-medium text-[#34D399]">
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
                                ? "bg-[#34D399]/10 text-[#34D399]"
                                : "bg-[#0B1220] text-[#64748B]"
                            }`}
                          >
                            {cap.label}
                          </div>
                        ))}
                      </div>

                      <div className="mt-3 flex flex-wrap gap-x-4 gap-y-1 text-[11px] text-[#94A3B8]">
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
                        <p className="text-[11px] text-[#64748B]">
                          {device.pending_commands > 0
                            ? `${device.pending_commands} command(s) queued`
                            : "Monitoring only • privileged actions need local PIN"}
                        </p>
                        <div className="flex flex-wrap gap-2">
                          <button
                            onClick={() => openCommandComposer(device.id, "request_checkin")}
                            className="rounded-lg border border-[#34D399]/40 bg-[#34D399]/10 px-3 py-1.5 text-xs font-medium text-[#34D399] hover:bg-[#34D399]/20"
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
                          {isAdmin && (
                            <button
                              onClick={() => deleteGuardDevice(device)}
                              disabled={guardDeviceActionBusy === device.id}
                              className="flex items-center gap-1.5 rounded-lg border border-red-500/40 bg-red-500/10 px-3 py-1.5 text-xs font-medium text-red-300 hover:bg-red-500/20 disabled:opacity-50"
                            >
                              <Trash2 className="h-3.5 w-3.5" />
                              {guardDeviceActionBusy === device.id ? "Removing..." : "Remove"}
                            </button>
                          )}
                        </div>
                      </div>
                    </div>
                  );
                })}
              </div>
            )}

            <div className="panel p-5">
              <div className="mb-4">
                <h2 className="text-sm font-semibold">Guard Command Center</h2>
                <p className="text-xs text-[#94A3B8]">
                  Every command requires a reason and is audited. Check-ins are available to
                  reviewers; location pings are admin-only and accepted while Guard is armed.
                </p>
              </div>
              <form onSubmit={reviewGuardCommand} className="grid gap-3 lg:grid-cols-4">
                <label className="block text-xs text-[#94A3B8]">
                  Device
                  <select
                    value={commandDeviceId}
                    onChange={(e) => setCommandDeviceId(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-2 text-xs text-[#F8FAFC]"
                  >
                    <option value="">Select device</option>
                    {guardDevices.map((device) => (
                      <option key={device.id} value={device.id}>
                        {device.label || device.user_email || device.id.slice(0, 8)}
                      </option>
                    ))}
                  </select>
                </label>
                <label className="block text-xs text-[#94A3B8]">
                  Command
                  <select
                    value={commandType}
                    onChange={(e) => setCommandType(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-2 text-xs text-[#F8FAFC]"
                  >
                    <option value="request_checkin">Check-in request</option>
                    {isAdmin && (
                      <option value="request_location_ping">Location ping (admin only)</option>
                    )}
                  </select>
                </label>
                <label className="block text-xs text-[#94A3B8]">
                  Expires in (minutes)
                  <input
                    type="number"
                    min={1}
                    max={1440}
                    value={commandExpiry}
                    onChange={(e) => setCommandExpiry(e.target.value)}
                    className="mt-1 w-full rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-2 text-xs text-[#F8FAFC]"
                  />
                </label>
                <label className="block text-xs text-[#94A3B8] lg:col-span-4">
                  Reason (stored in command history and audit log)
                  <textarea
                    value={commandReason}
                    onChange={(e) => setCommandReason(e.target.value)}
                    rows={2}
                    minLength={3}
                    maxLength={500}
                    required
                    placeholder="Why is this command needed?"
                    className="mt-1 w-full rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-2 text-xs text-[#F8FAFC]"
                  />
                </label>
                <div className="flex flex-wrap items-center justify-between gap-3 lg:col-span-4">
                  <p className="text-[11px] text-amber-400/80">
                    Queued until the next device telemetry sync (up to 15 minutes).
                  </p>
                  <button
                    type="submit"
                    className="flex items-center gap-2 rounded-xl bg-[#34D399] px-4 py-2 text-xs font-semibold text-[#04110D] hover:brightness-105"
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
                <p className="mt-3 rounded-lg bg-[#34D399]/10 p-3 text-xs text-[#34D399]">
                  {commandNotice}
                </p>
              )}

              <div className="mt-5">
                <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
                  <h3 className="text-xs font-semibold text-[#F8FAFC]">Command history</h3>
                  <select
                    value={commandStatusFilter}
                    onChange={(e) => setCommandStatusFilter(e.target.value)}
                    className="rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-1.5 text-xs"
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
                  <p className="text-xs text-[#94A3B8]">No commands queued yet.</p>
                ) : (
                  <div className="overflow-x-auto">
                    <table className="w-full text-left text-xs">
                      <thead className="border-b border-white/[0.06] text-[#94A3B8]">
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
                      <tbody className="divide-y divide-white/[0.06]">
                        {filteredCommands.map((command) => (
                          <tr key={command.id}>
                            <td className="py-2.5 font-mono text-[11px] text-[#94A3B8]">
                              {new Date(command.requested_at).toLocaleString()}
                            </td>
                            <td className="py-2.5">{deviceLabel(command.device_id)}</td>
                            <td className="py-2.5 font-mono text-[11px] text-[#34D399]">
                              {command.command}
                            </td>
                            <td className="max-w-[220px] py-2.5 text-[11px] text-[#CBD5E1]">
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
                            <td className="py-2.5 text-[11px] text-[#94A3B8]">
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

            <div className="panel p-5">
              <div className="mb-4 flex flex-wrap items-center justify-between gap-3">
                <div>
                  <h2 className="text-sm font-semibold">Guard Event Timeline</h2>
                  <p className="text-xs text-[#94A3B8]">
                    Trigger, reply, SIM, lock and degraded-lockdown telemetry from device outboxes.
                  </p>
                </div>
                <select
                  value={guardDeviceFilter}
                  onChange={(e) => setGuardDeviceFilter(e.target.value)}
                  className="rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-2 text-xs"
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
                <p className="text-xs text-[#94A3B8]">No Guard events synced yet.</p>
              ) : (
                <div className="space-y-2">
                  {filteredGuardEvents.map((event) => (
                    <div
                      key={event.id}
                      className="flex flex-wrap items-start justify-between gap-3 rounded-xl bg-[#0B1220] px-4 py-3"
                    >
                      <div className="flex items-start gap-3">
                        <span
                          className={`mt-1 h-2 w-2 rounded-full ${
                            event.severity === "critical"
                              ? "bg-red-400"
                              : event.severity === "warning"
                                ? "bg-amber-400"
                                : "bg-[#34D399]"
                          }`}
                        />
                        <div>
                          <p className="text-xs font-medium text-[#F8FAFC]">
                            <span className="font-mono text-[#34D399]">{event.event_type}</span>
                            <span className="ml-2 text-[#94A3B8]">{event.source || "guard"}</span>
                          </p>
                          <p className="mt-0.5 text-xs text-[#CBD5E1]">{event.note}</p>
                          {(event.latitude != null || event.incident_id) && (
                            <p className="mt-1 font-mono text-[10px] text-[#64748B]">
                              {event.incident_id ? `incident ${event.incident_id.slice(0, 8)} ` : ""}
                              {event.latitude != null && event.longitude != null
                                ? `${event.latitude.toFixed(4)}, ${event.longitude.toFixed(4)}`
                                : ""}
                            </p>
                          )}
                        </div>
                      </div>
                      <span className="font-mono text-[10px] text-[#64748B]">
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
            <div className="flex flex-wrap items-center justify-between gap-3 panel p-4">
              <div>
                <h2 className="text-sm font-semibold">Guard Live Map</h2>
                <p className="text-xs text-[#94A3B8]">
                  Latest location only • OpenStreetMap tiles • refreshes every 12s while visible
                </p>
              </div>
              <button
                onClick={refreshLiveMap}
                className="flex items-center gap-2 rounded-xl border border-white/[0.06] bg-[#0B1220] px-3 py-1.5 text-xs hover:border-[#34D399]/50"
              >
                <RefreshCw className="h-3.5 w-3.5" /> Refresh map
              </button>
            </div>

            <LiveGuardMap
              devices={liveMap?.devices ?? []}
              emergencies={emergencies}
              onOpenCaseFile={openCaseFile}
            />

            <div className="panel p-5">
              <div className="mb-3 flex flex-wrap items-center justify-between gap-2">
                <div>
                  <h2 className="text-sm font-semibold">Active Emergencies</h2>
                  <p className="text-xs text-[#94A3B8]">
                    Guard incidents triggered in the last 30 minutes with a linked device event.
                  </p>
                </div>
                <span className="rounded-full bg-red-500/15 px-2.5 py-0.5 text-[11px] font-semibold text-red-400">
                  {emergencies.length} active
                </span>
              </div>
              {emergencies.length === 0 ? (
                <p className="text-xs text-[#94A3B8]">No active Guard emergencies.</p>
              ) : (
                <div className="grid gap-3 md:grid-cols-2">
                  {emergencies.map((emergency) => (
                    <div
                      key={emergency.incident_id}
                      className="rounded-xl border border-red-500/30 bg-red-500/5 p-4"
                    >
                      <div className="flex flex-wrap items-start justify-between gap-2">
                        <div>
                          <p className="text-sm font-semibold text-[#F8FAFC]">
                            {emergency.title}
                          </p>
                          <p className="text-[11px] text-[#94A3B8]">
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
                      <p className="mt-2 text-xs text-[#CBD5E1]">{emergency.note}</p>
                      <button
                        onClick={() => openCaseFile(emergency.incident_id)}
                        className="mt-3 flex items-center gap-1.5 rounded-lg border border-[#34D399]/40 bg-[#34D399]/10 px-2.5 py-1 text-[11px] font-medium text-[#34D399] hover:bg-[#34D399]/20"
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

        {tab === "logs" && <DeviceLogs token={token} isAdmin={isAdmin} />}

        {tab === "casefiles" && (
          <div className="grid gap-6 lg:grid-cols-3">
            <div className="space-y-3 lg:col-span-1">
              <div className="flex flex-wrap items-center justify-between gap-2 panel p-3">
                <h2 className="text-sm font-semibold">Case files</h2>
                <select
                  value={caseFileStatusFilter}
                  onChange={(e) => setCaseFileStatusFilter(e.target.value)}
                  className="rounded-lg border border-white/[0.06] bg-[#0B1220] px-2 py-1 text-[11px]"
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
                <div className="panel p-6 text-center text-xs text-[#94A3B8]">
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
                        ? "border-[#34D399] bg-[#34D399]/[0.06]"
                        : "border-white/[0.06] bg-[#0E1626] hover:border-white/[0.12]"
                    }`}
                  >
                    <div className="flex flex-wrap items-start justify-between gap-2">
                      <span className="text-sm font-semibold text-[#F8FAFC]">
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
                    <p className="mt-1 text-[11px] text-[#94A3B8]">
                      {file.category.replace(/_/g, " ")} • {file.incident_status.replace(/_/g, " ")} • v
                      {file.version} • {file.source}
                    </p>
                    <p className="mt-1 text-[11px] text-[#CBD5E1]">
                      Device: {file.device_name || "Not provided"} • IMEI:{" "}
                      {file.imei_masked || "Not provided"}
                    </p>
                    <p className="mt-1 text-[11px] text-[#CBD5E1]">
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

            <div className="panel p-5 lg:col-span-2">
              {caseFileLoading ? (
                <div className="flex items-center gap-2 text-xs text-[#94A3B8]">
                  <RefreshCw className="h-4 w-4 animate-spin text-[#34D399]" /> Loading case file...
                </div>
              ) : caseFileError ? (
                <p className="rounded-lg bg-red-500/10 p-3 text-xs text-red-400">{caseFileError}</p>
              ) : !selectedCaseFile ? (
                <p className="text-xs text-[#94A3B8]">
                  Select a case file from the list, live map, or incident review panel.
                </p>
              ) : (
                <div className="space-y-4">
                  <div className="flex flex-wrap items-start justify-between gap-3">
                    <div>
                      <h2 className="text-base font-semibold">{selectedCaseFile.title}</h2>
                      <p className="text-xs text-[#94A3B8]">
                        {selectedCaseFile.category.replace(/_/g, " ")} • incident{" "}
                        {selectedCaseFile.incident_id.slice(0, 8)} •{" "}
                        {selectedCaseFile.owner.name || selectedCaseFile.owner.email}
                      </p>
                    </div>
                    <div className="flex flex-wrap items-center gap-2">
                      <span className="rounded-full bg-white/[0.06] px-2.5 py-0.5 text-[10px] text-[#CBD5E1]">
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
                        className="flex items-center gap-1.5 rounded-lg border border-[#34D399]/40 bg-[#34D399]/10 px-3 py-1.5 text-[11px] font-medium text-[#34D399] hover:bg-[#34D399]/20 disabled:cursor-not-allowed disabled:opacity-40"
                      >
                        <Download className="h-3.5 w-3.5" /> Download PDF
                      </button>
                      <button
                        onClick={copyCaseFileText}
                        disabled={!selectedCaseFile.draft_text}
                        className="flex items-center gap-1.5 rounded-lg border border-white/[0.08] bg-white/[0.04] px-3 py-1.5 text-[11px] font-medium text-[#CBD5E1] hover:bg-white/[0.08] disabled:cursor-not-allowed disabled:opacity-40"
                      >
                        <Copy className="h-3.5 w-3.5" /> Copy GD
                      </button>
                      <a
                        href="https://gd.police.gov.bd/"
                        target="_blank"
                        rel="noreferrer"
                        className="flex items-center gap-1.5 rounded-lg border border-[#60A5FA]/40 bg-[#60A5FA]/10 px-3 py-1.5 text-[11px] font-medium text-[#60A5FA] hover:bg-[#60A5FA]/20"
                      >
                        <ExternalLink className="h-3.5 w-3.5" /> Online GD
                      </a>
                      <button
                        onClick={() => openCaseFile(selectedCaseFile.incident_id)}
                        disabled={caseFileLoading}
                        className="flex items-center gap-1.5 rounded-lg border border-white/[0.08] bg-white/[0.04] px-3 py-1.5 text-[11px] font-medium text-[#CBD5E1] hover:bg-white/[0.08] disabled:opacity-40"
                      >
                        <RefreshCw
                          className={`h-3.5 w-3.5 ${caseFileLoading ? "animate-spin" : ""}`}
                        />{" "}
                        Refresh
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
                    <p className="rounded-lg bg-[#34D399]/10 p-3 text-xs text-[#34D399]">
                      {caseFileNotice}
                    </p>
                  )}

                  <p className="rounded-xl border border-amber-500/30 bg-amber-500/10 p-3 text-[11px] font-semibold text-amber-300">
                    {selectedCaseFile.disclaimer}
                  </p>

                  {selectedCaseFile.case_file_status === "pending" && (
                    <p className="rounded-xl border border-white/[0.06] bg-[#0B1220] p-3 text-xs text-[#94A3B8]">
                      Case file pending: the draft is generated on the device at trigger time and
                      synced when connectivity returns.
                    </p>
                  )}

                  <div className="grid gap-2 text-xs sm:grid-cols-2">
                    <div className="rounded-xl bg-[#0B1220] p-3">
                      <span className="text-[#94A3B8]">Occurred</span>
                      <p className="mt-0.5 text-[#F8FAFC]">
                        {caseFilePayload.occurred_at
                          ? new Date(caseFilePayload.occurred_at).toLocaleString()
                          : "Not provided"}
                      </p>
                    </div>
                    <div className="rounded-xl bg-[#0B1220] p-3">
                      <span className="text-[#94A3B8]">Location</span>
                      <p className="mt-0.5 text-[#F8FAFC]">
                        {caseFilePayload.location || "Not provided"}
                        {caseFilePayload.location_accuracy_meters != null
                          ? ` (±${Math.round(caseFilePayload.location_accuracy_meters)}m)`
                          : ""}
                      </p>
                    </div>
                    <div className="rounded-xl bg-[#0B1220] p-3">
                      <span className="text-[#94A3B8]">Device</span>
                      <p className="mt-0.5 text-[#F8FAFC]">
                        {caseFilePayload.device_description || "Not provided"}
                      </p>
                    </div>
                    <div className="rounded-xl bg-[#0B1220] p-3">
                      <span className="text-[#94A3B8]">IMEI (masked)</span>
                      <p className="mt-0.5 font-mono text-[#F8FAFC]">
                        {caseFilePayload.imei_masked || "Not provided"}
                      </p>
                    </div>
                    <div className="rounded-xl bg-[#0B1220] p-3">
                      <span className="text-[#94A3B8]">Coordinates</span>
                      {selectedCaseFile.coordinates ? (
                        <p className="mt-0.5 font-mono text-[#F8FAFC]">
                          {selectedCaseFile.coordinates.latitude.toFixed(5)},{" "}
                          {selectedCaseFile.coordinates.longitude.toFixed(5)}
                          <a
                            href={`https://www.openstreetmap.org/?mlat=${selectedCaseFile.coordinates.latitude}&mlon=${selectedCaseFile.coordinates.longitude}#map=16/${selectedCaseFile.coordinates.latitude}/${selectedCaseFile.coordinates.longitude}`}
                            target="_blank"
                            rel="noreferrer"
                            className="ml-2 text-[#34D399] underline"
                          >
                            map
                          </a>
                        </p>
                      ) : (
                        <p className="mt-0.5 text-[#94A3B8]">
                          {caseFilePayload.coordinates_available
                            ? "Available to authorized admins only"
                            : "Not provided"}
                        </p>
                      )}
                    </div>
                    <div className="rounded-xl bg-[#0B1220] p-3">
                      <span className="text-[#94A3B8]">Draft source</span>
                      <p className="mt-0.5 text-[#F8FAFC]">
                        {selectedCaseFile.draft_source || "pending"} • v
                        {selectedCaseFile.draft_version ?? "?"}
                        {selectedCaseFile.draft_created_at
                          ? ` • ${new Date(selectedCaseFile.draft_created_at).toLocaleString()}`
                          : ""}
                      </p>
                    </div>
                  </div>

                  <div>
                    <h3 className="mb-2 text-xs font-semibold text-[#F8FAFC]">
                      Missing information
                    </h3>
                    {selectedCaseFile.missing_information.length === 0 ? (
                      <p className="text-xs text-[#94A3B8]">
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

                  <div className="rounded-xl border border-[#60A5FA]/25 bg-[#60A5FA]/[0.06] p-3">
                    <h3 className="text-xs font-semibold text-[#F8FAFC]">Police filing pack</h3>
                    <p className="mt-1 text-[11px] text-[#CBD5E1]">
                      Device: {selectedCaseFile.device_name || caseFilePayload.device_description || "Not provided"} • IMEI:{" "}
                      {selectedCaseFile.imei_masked || caseFilePayload.imei_masked || "Not provided"}
                    </p>
                    <ul className="mt-2 space-y-1 text-[11px] text-[#CBD5E1]">
                      <li>• Guardian GD draft (copy or download the PDF above)</li>
                      <li>• Owner NID copy and original purchase invoice</li>
                      <li>• 15-digit IMEI from the box or invoice</li>
                      <li>• File at the nearest Thana or https://gd.police.gov.bd/</li>
                      <li>• Keep the GD receipt for SIM replacement and BTRC/NEIR follow-up</li>
                    </ul>
                    <p className="mt-2 text-[10px] text-[#94A3B8]">
                      Reviewer approval is internal only. It does not submit a GD to the police; an
                      authorized person must file it and record the receipt.
                    </p>
                  </div>

                  {(caseFilePayload.actions_completed?.length ?? 0) > 0 && (
                    <div>
                      <h3 className="mb-2 text-xs font-semibold text-[#F8FAFC]">
                        Protection actions completed
                      </h3>
                      <ul className="space-y-1 text-xs text-[#CBD5E1]">
                        {caseFilePayload.actions_completed?.map((action) => (
                          <li key={action}>• {action}</li>
                        ))}
                      </ul>
                    </div>
                  )}

                  <div>
                    <h3 className="mb-2 text-xs font-semibold text-[#F8FAFC]">
                      Timeline ({selectedCaseFile.timeline.length})
                    </h3>
                    {selectedCaseFile.timeline.length === 0 ? (
                      <p className="text-xs text-[#94A3B8]">No timeline events recorded.</p>
                    ) : (
                      <div className="max-h-64 space-y-2 overflow-y-auto">
                        {selectedCaseFile.timeline.map((entry, index) => (
                          <div
                            key={`${entry.timestamp}-${index}`}
                            className="rounded-xl bg-[#0B1220] px-3 py-2"
                          >
                            <p className="text-[11px] font-medium text-[#F8FAFC]">
                              <span className="font-mono text-[#34D399]">{entry.event_type}</span>
                              <span className="ml-2 text-[#94A3B8]">{entry.actor_role}</span>
                            </p>
                            <p className="text-xs text-[#CBD5E1]">{entry.note}</p>
                            <p className="mt-0.5 font-mono text-[10px] text-[#64748B]">
                              {new Date(entry.timestamp).toLocaleString()}
                            </p>
                          </div>
                        ))}
                      </div>
                    )}
                  </div>

                  <div>
                    <h3 className="mb-2 text-xs font-semibold text-[#F8FAFC]">Full draft</h3>
                    <pre className="max-h-96 overflow-y-auto whitespace-pre-wrap rounded-xl bg-[#0B1220] p-4 text-[11px] leading-relaxed text-[#CBD5E1]">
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
          <div className="panel p-5">
            <div className="space-y-2 text-xs">
              {auditLogs.map((log) => (
                <div
                  key={log.id}
                  className="flex flex-wrap items-center justify-between gap-2 rounded-xl bg-[#0B1220] px-4 py-3"
                >
                  <div>
                    <span className="font-mono font-semibold text-[#34D399]">{log.action}</span>
                    <span className="ml-2 text-[#94A3B8]">
                      by {log.actor_role} ({log.resource_type})
                    </span>
                  </div>
                  <span className="font-mono text-[11px] text-[#94A3B8]">{log.created_at}</span>
                </div>
              ))}
            </div>
          </div>
        )}
      </main>

      {commandConfirmOpen && (
        <div className="fixed inset-0 z-[1000] flex items-center justify-center bg-black/70 p-4">
          <div className="w-full max-w-md panel p-6 shadow-2xl">
            <div className="mb-4 flex items-center justify-between">
              <h2 className="text-sm font-semibold">Confirm Guard command</h2>
              <button
                onClick={() => setCommandConfirmOpen(false)}
                className="rounded-lg p-1 text-[#94A3B8] hover:bg-white/[0.06] hover:text-[#F8FAFC]"
                aria-label="Close"
              >
                <X className="h-4 w-4" />
              </button>
            </div>
            <div className="space-y-2 text-xs">
              <div className="flex justify-between rounded-xl bg-[#0B1220] p-3">
                <span className="text-[#94A3B8]">Device</span>
                <span className="font-medium text-[#F8FAFC]">
                  {deviceLabel(commandDeviceId)}
                </span>
              </div>
              <div className="flex justify-between rounded-xl bg-[#0B1220] p-3">
                <span className="text-[#94A3B8]">Command</span>
                <span className="font-mono text-[#34D399]">{commandType}</span>
              </div>
              <div className="flex justify-between rounded-xl bg-[#0B1220] p-3">
                <span className="text-[#94A3B8]">Expires in</span>
                <span className="font-medium text-[#F8FAFC]">{commandExpiry} minutes</span>
              </div>
              <div className="rounded-xl bg-[#0B1220] p-3">
                <span className="text-[#94A3B8]">Reason</span>
                <p className="mt-1 text-[#F8FAFC]">{commandReason.trim()}</p>
              </div>
            </div>
            <p className="mt-4 rounded-xl border border-amber-500/30 bg-amber-500/10 p-3 text-[11px] text-amber-300">
              This command is queued until the next device telemetry sync (up to 15 minutes).
              The command, reason, and your role are recorded in the audit log.
            </p>
            <div className="mt-5 flex justify-end gap-2">
              <button
                onClick={() => setCommandConfirmOpen(false)}
                className="rounded-xl border border-white/[0.06] px-4 py-2 text-xs text-[#94A3B8] hover:border-white/[0.12] hover:text-[#F8FAFC]"
              >
                Cancel
              </button>
              <button
                onClick={submitGuardCommand}
                disabled={commandBusy}
                className="flex items-center gap-2 rounded-xl bg-[#34D399] px-4 py-2 text-xs font-semibold text-[#04110D] hover:brightness-105 disabled:opacity-50"
              >
                <Send className="h-3.5 w-3.5" />
                {commandBusy ? "Queueing..." : "Confirm & queue"}
              </button>
            </div>
          </div>
        </div>
      )}

      <EmergencyMode
        emergencies={liveMap?.emergencies ?? []}
        token={token}
        onOpenLiveMap={() => setTab("live")}
        onOpenIncident={openIncidentById}
      />

      <CommandPalette
        open={paletteOpen}
        onClose={() => setPaletteOpen(false)}
        incidents={incidents}
        guardDevices={guardDevices}
        users={users}
        onNavigate={setTab}
        onOpenIncident={selectIncident}
        onOpenCaseFile={openCaseFile}
        onRefresh={() => loadAllData(token)}
      />

      <AiCopilot token={token} />
    </div>
  );
}
