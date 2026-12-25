"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import {
  FileText,
  Search,
  ShieldAlert,
  Smartphone,
  User,
  X,
  type LucideIcon,
  Activity,
  Bot,
  ClipboardList,
  Database,
  FileSearch,
  Map,
  Microscope,
  Radio,
  ScrollText,
  Users,
  Shield,
  Workflow,
} from "lucide-react";
import type { AdminGuardDevice, AdminIncident, AdminUser, CaseFileListItem } from "@/lib/api";
import {
  navigationForRole,
  type NavIcon,
  type TabId,
} from "@/lib/navigation";
import { classNames, deviceName, humanize, ownerLabel } from "@/lib/admin-ui";

const ICONS: Record<NavIcon, LucideIcon> = {
  activity: Activity,
  incident: ShieldAlert,
  device: Smartphone,
  map: Map,
  casefile: FileText,
  intake: ClipboardList,
  logs: ScrollText,
  automation: Bot,
  users: Users,
  appcontrol: Radio,
  knowledge: Database,
  monitoring: Microscope,
  pipeline: Workflow,
  audit: FileSearch,
};

type Item = {
  id: string;
  label: string;
  hint?: string;
  group: string;
  icon: React.ReactNode;
  run: () => void;
};

export default function CommandPalette({
  open,
  onClose,
  role,
  incidents,
  devices,
  users,
  caseFiles,
  criticalCount,
  onNavigate,
  onOpenEmergency,
  onOpenIncident,
  onOpenCaseFile,
  onOpenGuard,
  onRefresh,
}: {
  open: boolean;
  onClose: () => void;
  role: string;
  incidents: AdminIncident[];
  devices: AdminGuardDevice[];
  users: AdminUser[];
  caseFiles: CaseFileListItem[];
  criticalCount: number;
  onNavigate: (tab: TabId) => void;
  onOpenEmergency: () => void;
  onOpenIncident: (incidentId: string) => void;
  onOpenCaseFile: (incidentId: string) => void;
  onOpenGuard: (deviceId: string) => void;
  onRefresh: () => void;
}) {
  const [query, setQuery] = useState("");
  const [active, setActive] = useState(0);
  const inputRef = useRef<HTMLInputElement>(null);
  const listRef = useRef<HTMLDivElement>(null);

  useEffect(() => {
    if (!open) return;
    setQuery("");
    setActive(0);
    window.setTimeout(() => inputRef.current?.focus(), 30);
  }, [open]);

  useEffect(() => {
    if (!open) return;
    const onKey = (event: KeyboardEvent) => {
      if (event.key === "Escape") onClose();
    };
    window.addEventListener("keydown", onKey);
    return () => window.removeEventListener("keydown", onKey);
  }, [open, onClose]);

  useEffect(() => {
    if (!open) return;
    const previous = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => {
      document.body.style.overflow = previous;
    };
  }, [open]);



  const items = useMemo<Item[]>(() => {
    const navigation: Item[] = navigationForRole(role).flatMap((group) =>
      group.items.map((item) => {
        const Icon = ICONS[item.icon];
        return {
          id: `nav:${item.id}`,
          label: item.label,
          hint: item.description,
          group: "Navigate",
          icon: <Icon className="h-4 w-4" />,
          run: () => onNavigate(item.id),
        };
      })
    );

    const action: Item[] = [
      {
        id: "action:emergency",
        label: "Open emergency response",
        hint: criticalCount > 0 ? `${criticalCount} active critical items` : "No active critical items",
        group: "Actions",
        icon: <ShieldAlert className="h-4 w-4" />,
        run: onOpenEmergency,
      },
      {
        id: "action:refresh",
        label: "Refresh dashboard data",
        hint: "Poll backend now",
        group: "Actions",
        icon: <Shield className="h-4 w-4" />,
        run: onRefresh,
      },
    ];

    const incidentItems: Item[] = incidents.slice(0, 80).map((incident) => ({
      id: `incident:${incident.id}`,
      label: incident.title,
      hint: `${humanize(incident.category)} · ${humanize(incident.status)} · ${incident.device_name || "Unknown device"}`,
      group: "Incidents",
      icon: <ShieldAlert className="h-4 w-4" />,
      run: () => onOpenIncident(incident.id),
    }));

    const deviceItems: Item[] = devices.slice(0, 60).map((device) => ({
      id: `device:${device.id}`,
      label: deviceName(device),
      hint: `${ownerLabel(device)} · ${device.online ? "online" : "offline"}${device.lockdown_active ? " · lockdown" : ""}`,
      group: "Devices",
      icon: <Smartphone className="h-4 w-4" />,
      run: () => onOpenGuard(device.id),
    }));

    const caseItems: Item[] = caseFiles.slice(0, 50).map((file) => ({
      id: `case:${file.id}`,
      label: file.incident_title,
      hint: `${humanize(file.category)} · ${humanize(file.case_file_status)} · v${file.version}`,
      group: "Case files",
      icon: <FileText className="h-4 w-4" />,
      run: () => onOpenCaseFile(file.incident_id),
    }));

    const userItems: Item[] = users.slice(0, 40).map((user) => ({
      id: `user:${user.id}`,
      label: user.full_name || user.email,
      hint: `${user.email} · ${user.role}${user.is_active ? "" : " · blocked"}`,
      group: "Users",
      icon: <User className="h-4 w-4" />,
      run: () => onNavigate("users"),
    }));

    return [...action, ...navigation, ...incidentItems, ...deviceItems, ...caseItems, ...userItems];
  }, [
    role,
    incidents,
    devices,
    users,
    caseFiles,
    criticalCount,
    onNavigate,
    onOpenEmergency,
    onRefresh,
    onOpenIncident,
    onOpenCaseFile,
    onOpenGuard,
  ]);

  const filtered = useMemo(() => {
    const needle = query.trim().toLowerCase();
    if (!needle) return items.slice(0, 30);
    return items
      .filter((item) => `${item.label} ${item.hint || ""} ${item.group}`.toLowerCase().includes(needle))
      .slice(0, 40);
  }, [items, query]);

  useEffect(() => {
    setActive(0);
  }, [query]);

  useEffect(() => {
    if (!open) return;
    setActive((current) => Math.min(current, Math.max(0, filtered.length - 1)));
  }, [open, filtered.length]);

  const run = (item: Item) => {
    item.run();
    onClose();
  };

  if (!open) return null;

  return (
    <div className="fixed inset-0 z-[1250] flex items-start justify-center p-4 pt-[8vh]">
      <button type="button" aria-label="Close search" className="absolute inset-0 bg-ink/35 backdrop-blur-sm" onClick={onClose} />
      <div role="dialog" aria-modal="true" aria-label="Search and commands" className="relative z-10 w-full max-w-2xl overflow-hidden rounded-2xl border border-line bg-surface shadow-float">
        <div className="flex items-center gap-3 border-b border-line px-4">
          <Search className="h-4 w-4 shrink-0 text-muted" />
          <input
            ref={inputRef}
            value={query}
            onChange={(event) => setQuery(event.target.value)}
            onKeyDown={(event) => {
              if (event.key === "ArrowDown") {
                event.preventDefault();
                setActive((current) => Math.min(filtered.length - 1, current + 1));
              } else if (event.key === "ArrowUp") {
                event.preventDefault();
                setActive((current) => Math.max(0, current - 1));
              } else if (event.key === "Enter" && filtered[active]) {
                event.preventDefault();
                run(filtered[active]);
              }
            }}
            placeholder="Search pages, incidents, devices, case files, users…"
            className="h-12 min-w-0 flex-1 bg-transparent text-sm text-ink outline-none placeholder:text-muted"
          />
          <button type="button" onClick={onClose} className="btn-ghost h-7 w-7 px-0" aria-label="Close">
            <X className="h-4 w-4" />
          </button>
        </div>
        <div ref={listRef} className="max-h-[26rem] overflow-y-auto p-2 thin-scrollbar">
          {filtered.length === 0 ? (
            <p className="px-3 py-10 text-center text-sm text-muted">No matching pages or records.</p>
          ) : (
            filtered.map((item, index) => (
              <button
                key={item.id}
                type="button"
                onMouseEnter={() => setActive(index)}
                onClick={() => run(item)}
                className={classNames(
                  "flex w-full items-center gap-3 rounded-lg px-3 py-2.5 text-left transition",
                  index === active ? "bg-brand-soft text-brand-strong" : "text-ink hover:bg-subtle"
                )}
              >
                <span className={index === active ? "text-brand-strong" : "text-muted"}>{item.icon}</span>
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm font-medium">{item.label}</span>
                  {item.hint && <span className={classNames("block truncate text-xs", index === active ? "text-brand-strong/75" : "text-muted")}>{item.hint}</span>}
                </span>
                <span className={classNames("shrink-0 text-xs", index === active ? "text-brand-strong/70" : "text-muted")}>{item.group}</span>
              </button>
            ))
          )}
        </div>
        <div className="flex items-center justify-between border-t border-line bg-subtle px-3 py-2 text-xs text-muted">
          <span>↑↓ navigate · Enter open · Esc close</span>
          <span>{filtered.length} results</span>
        </div>
      </div>
    </div>
  );
}
