"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import {
  ArrowRight,
  Command,
  FileText,
  FileWarning,
  ScrollText,
  Search,
  Smartphone,
  Users,
} from "lucide-react";
import type { AdminGuardDevice, AdminIncident, AdminUser } from "@/lib/api";
import type { TabId } from "@/lib/navigation";

type Props = {
  open: boolean;
  onClose: () => void;
  incidents: AdminIncident[];
  guardDevices: AdminGuardDevice[];
  users: AdminUser[];
  onNavigate: (tab: TabId) => void;
  onOpenIncident: (incident: AdminIncident) => void;
  onOpenCaseFile: (incidentId: string) => void;
  onRefresh: () => void;
};

type PaletteItem = {
  id: string;
  label: string;
  hint?: string;
  group: "Navigate" | "Incidents" | "Devices" | "Users" | "Actions";
  icon: React.ReactNode;
  run: () => void;
};

function pretty(value?: string) {
  if (!value) return "";
  return value.replace(/_/g, " ").replace(/\b\w/g, (char) => char.toUpperCase());
}

export default function CommandPalette({
  open,
  onClose,
  incidents,
  guardDevices,
  users,
  onNavigate,
  onOpenIncident,
  onOpenCaseFile,
  onRefresh,
}: Props) {
  const [query, setQuery] = useState("");
  const [active, setActive] = useState(0);
  const inputRef = useRef<HTMLInputElement>(null);
  const listRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (open) {
      setQuery("");
      setActive(0);
      window.setTimeout(() => inputRef.current?.focus(), 20);
    }
  }, [open]);

  const items = useMemo<PaletteItem[]>(() => {
    const navigation: PaletteItem[] = [
      { id: "nav-overview", label: "Overview", group: "Navigate", icon: <Command className="h-3.5 w-3.5" />, run: () => onNavigate("overview") },
      { id: "nav-command", label: "AI Command Center", group: "Navigate", icon: <Command className="h-3.5 w-3.5" />, run: () => onNavigate("command") },
      { id: "nav-incidents", label: "Incident Review", group: "Navigate", icon: <FileWarning className="h-3.5 w-3.5" />, run: () => onNavigate("incidents") },
      { id: "nav-casefiles", label: "Case Files", group: "Navigate", icon: <FileText className="h-3.5 w-3.5" />, run: () => onNavigate("casefiles") },
      { id: "nav-guard", label: "Guard Devices", group: "Navigate", icon: <Smartphone className="h-3.5 w-3.5" />, run: () => onNavigate("guard") },
      { id: "nav-live", label: "Live Map", group: "Navigate", icon: <Smartphone className="h-3.5 w-3.5" />, run: () => onNavigate("live") },
      { id: "nav-logs", label: "Tester Logs", group: "Navigate", icon: <ScrollText className="h-3.5 w-3.5" />, run: () => onNavigate("logs") },
      { id: "nav-users", label: "Users & Roles", group: "Navigate", icon: <Users className="h-3.5 w-3.5" />, run: () => onNavigate("users") },
      { id: "nav-monitoring", label: "AI & ML Monitor", group: "Navigate", icon: <Command className="h-3.5 w-3.5" />, run: () => onNavigate("monitoring") },
      { id: "nav-audit", label: "Audit Logs", group: "Navigate", icon: <FileText className="h-3.5 w-3.5" />, run: () => onNavigate("audit") },
    ];

    const incidentItems: PaletteItem[] = incidents.slice(0, 60).map((incident) => ({
      id: `incident-${incident.id}`,
      label: incident.title,
      hint: `${pretty(incident.category)} • ${pretty(incident.status)}${incident.device_name ? ` • ${incident.device_name}` : ""}`,
      group: "Incidents",
      icon: <FileWarning className="h-3.5 w-3.5" />,
      run: () => onOpenIncident(incident),
    }));

    const deviceItems: PaletteItem[] = guardDevices.slice(0, 40).map((device) => ({
      id: `device-${device.id}`,
      label: device.label || device.model || "Android device",
      hint: `${device.user_email || device.user_name || "owner"} • ${device.online ? "online" : "offline"}${device.armed ? " • armed" : ""}`,
      group: "Devices",
      icon: <Smartphone className="h-3.5 w-3.5" />,
      run: () => onNavigate("guard"),
    }));

    const userItems: PaletteItem[] = users.slice(0, 40).map((user) => ({
      id: `user-${user.id}`,
      label: user.full_name || user.email,
      hint: `${user.email} • ${pretty(user.role)}`,
      group: "Users",
      icon: <Users className="h-3.5 w-3.5" />,
      run: () => onNavigate("users"),
    }));

    const caseFileItems: PaletteItem[] = incidents
      .filter((incident) => incident.has_case_file)
      .slice(0, 30)
      .map((incident) => ({
        id: `casefile-${incident.id}`,
        label: `Case file: ${incident.title}`,
        hint: `${pretty(incident.case_file_status)}${incident.device_name ? ` • ${incident.device_name}` : ""}`,
        group: "Actions",
        icon: <FileText className="h-3.5 w-3.5" />,
        run: () => onOpenCaseFile(incident.id),
      }));

    const actions: PaletteItem[] = [
      {
        id: "action-refresh",
        label: "Refresh all dashboard data",
        group: "Actions",
        icon: <ArrowRight className="h-3.5 w-3.5" />,
        run: onRefresh,
      },
      {
        id: "action-live",
        label: "Open live guard map",
        group: "Actions",
        icon: <Smartphone className="h-3.5 w-3.5" />,
        run: () => onNavigate("live"),
      },
      {
        id: "action-queue",
        label: "Open the review queue",
        group: "Actions",
        icon: <FileWarning className="h-3.5 w-3.5" />,
        run: () => onNavigate("incidents"),
      },
    ];

    return [...actions, ...navigation, ...incidentItems, ...caseFileItems, ...deviceItems, ...userItems];
  }, [incidents, guardDevices, users, onNavigate, onOpenIncident, onOpenCaseFile, onRefresh]);

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase();
    if (!needle) return items.slice(0, 12);
    return items
      .filter((item) => `${item.label} ${item.hint || ""} ${item.group}`.toLowerCase().includes(needle))
      .slice(0, 14);
  }, [items, query]);

  useEffect(() => {
    setActive(0);
  }, [query]);

  useEffect(() => {
    if (!open) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") {
        event.preventDefault();
        onClose();
        return;
      }
      if (event.key === "ArrowDown") {
        event.preventDefault();
        setActive((current) => (filtered.length === 0 ? 0 : (current + 1) % filtered.length));
        return;
      }
      if (event.key === "ArrowUp") {
        event.preventDefault();
        setActive((current) =>
          filtered.length === 0 ? 0 : (current - 1 + filtered.length) % filtered.length
        );
        return;
      }
      if (event.key === "Enter") {
        const item = filtered[active];
        if (item) {
          event.preventDefault();
          item.run();
          onClose();
        }
      }
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [open, filtered, active, onClose]);

  useEffect(() => {
    const node = listRef.current?.querySelector<HTMLElement>(`[data-index="${active}"]`);
    node?.scrollIntoView({ block: "nearest" });
  }, [active]);

  if (!open) return null;

  let lastGroup = "";

  return (
    <div className="fixed inset-0 z-[80] flex items-start justify-center bg-[#1F2421]/18 backdrop-blur-md p-4 pt-[12vh] backdrop-blur-sm">
      <div
        className="w-full max-w-xl overflow-hidden rounded-2xl border border-[#1F2421]/[0.10] bg-white/75 backdrop-blur-2xl shadow-[0_40px_120px_-30px_rgba(0,0,0,0.95)]"
        role="dialog"
        aria-modal="true"
        aria-label="Command palette"
      >
        <div className="flex items-center gap-2 border-b border-[#1F2421]/[0.08] px-4 py-3">
          <Search className="h-4 w-4 text-[#78817B]" />
          <input
            ref={inputRef}
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            placeholder="Search incidents, devices, users, or actions…"
            className="flex-1 bg-transparent text-sm text-[#1F2421] outline-none placeholder:text-[#78817B]"
          />
          <kbd className="rounded-md border border-[#1F2421]/[0.09] bg-white/60 px-1.5 py-0.5 text-[10px] text-[#78817B]">
            Esc
          </kbd>
        </div>

        <div ref={listRef} className="max-h-[55vh] overflow-y-auto p-2">
          {filtered.length === 0 ? (
            <p className="px-3 py-8 text-center text-xs text-[#78817B]">
              No matching incidents, devices, users, or actions.
            </p>
          ) : (
            filtered.map((item, index) => {
              const showGroup = item.group !== lastGroup;
              lastGroup = item.group;
              return (
                <React.Fragment key={item.id}>
                  {showGroup && (
                    <p className="px-3 pb-1 pt-2.5 text-[9px] font-semibold uppercase tracking-[0.16em] text-[#78817B]">
                      {item.group}
                    </p>
                  )}
                  <button
                    data-index={index}
                    onMouseEnter={() => setActive(index)}
                    onClick={() => {
                      item.run();
                      onClose();
                    }}
                    className={`flex w-full items-center gap-3 rounded-lg px-3 py-2 text-left transition ${
                      active === index
                        ? "bg-[#5F7562]/12 text-[#1F2421]"
                        : "text-[#2C322E] hover:bg-white/60"
                    }`}
                  >
                    <span className={active === index ? "text-[#4E6351]" : "text-[#78817B]"}>
                      {item.icon}
                    </span>
                    <span className="min-w-0 flex-1">
                      <span className="block truncate text-xs font-medium">{item.label}</span>
                      {item.hint && (
                        <span className="block truncate text-[10px] text-[#78817B]">{item.hint}</span>
                      )}
                    </span>
                    {active === index && <ArrowRight className="h-3 w-3 shrink-0 text-[#4E6351]" />}
                  </button>
                </React.Fragment>
              );
            })
          )}
        </div>
      </div>
    </div>
  );
}
