"use client";

import React, { useEffect, useState } from "react";
import {
  Activity,
  Bot,
  ChevronRight,
  ClipboardList,
  Database,
  FileSearch,
  FileText,
  LogOut,
  Map,
  Menu,
  Microscope,
  Moon,
  Radio,
  RefreshCw,
  ScrollText,
  Search,
  Shield,
  ShieldAlert,
  Smartphone,
  Sparkles,
  Sun,
  Users,
  Workflow,
  X,
} from "lucide-react";
import type { LucideIcon } from "lucide-react";
import {
  navigationForRole,
  tabDescription,
  tabLabel,
  type NavIcon,
  type TabId,
} from "@/lib/navigation";
import type { CriticalItem } from "@/lib/admin-ui";
import { classNames, elapsedLabel } from "@/lib/admin-ui";
import AlertBox from "@/components/admin/AlertBox";

const NAV_ICONS: Record<NavIcon, LucideIcon> = {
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

function Brand() {
  return (
    <div className="flex items-center gap-3">
      <div className="grid h-10 w-10 shrink-0 place-items-center rounded-xl bg-brand text-brand-fg shadow-sm">
        <Shield className="h-5 w-5" strokeWidth={2} />
      </div>
      <div className="min-w-0">
        <p className="truncate text-sm font-semibold tracking-tight text-ink">Guardian AI</p>
        <p className="text-xs text-muted">Operations console</p>
      </div>
    </div>
  );
}

function Sidebar({
  role,
  name,
  email,
  tab,
  onNavigate,
  onLogout,
  onClose,
}: {
  role: string;
  name?: string;
  email?: string;
  tab: TabId;
  onNavigate: (tab: TabId) => void;
  onLogout: () => void;
  onClose?: () => void;
}) {
  const groups = navigationForRole(role);
  return (
    <div className="flex h-full flex-col">
      <div className="flex items-center justify-between gap-3 px-5 py-5">
        <Brand />
        {onClose && (
          <button type="button" onClick={onClose} className="btn-ghost h-8 w-8 px-0" aria-label="Close navigation">
            <X className="h-4 w-4" />
          </button>
        )}
      </div>

      <nav className="flex-1 overflow-y-auto px-3 pb-4 thin-scrollbar" aria-label="Primary navigation">
        {groups.map((group) => (
          <div key={group.id} className="mb-5">
            <p className="mb-2 px-3 text-xs font-semibold uppercase tracking-[0.12em] text-muted">
              {group.label}
            </p>
            <div className="space-y-1">
              {group.items.map((item) => {
                const Icon = NAV_ICONS[item.icon];
                const active = tab === item.id;
                return (
                  <button
                    key={item.id}
                    type="button"
                    onClick={() => {
                      onNavigate(item.id);
                      onClose?.();
                    }}
                    aria-current={active ? "page" : undefined}
                    className={classNames(
                      "group flex w-full items-center gap-3 rounded-lg px-3 py-2 text-left text-sm transition",
                      active
                        ? "bg-brand-soft font-semibold text-brand-strong"
                        : "text-muted hover:bg-subtle hover:text-ink"
                    )}
                  >
                    <Icon className="h-4 w-4 shrink-0" strokeWidth={active ? 2.2 : 1.8} />
                    <span className="min-w-0 flex-1 truncate">{item.label}</span>
                    {active && <ChevronRight className="h-3.5 w-3.5 shrink-0 opacity-70" />}
                  </button>
                );
              })}
            </div>
          </div>
        ))}
      </nav>

      <div className="border-t border-line p-3">
        <div className="flex items-center gap-3 rounded-xl bg-subtle px-3 py-3">
          <div className="grid h-9 w-9 shrink-0 place-items-center rounded-full bg-brand-soft text-sm font-semibold text-brand-strong">
            {(name || email || role || "A").slice(0, 1).toUpperCase()}
          </div>
          <div className="min-w-0 flex-1">
            <p className="truncate text-sm font-medium text-ink">{name || email || "Administrator"}</p>
            <p className="truncate text-xs capitalize text-muted">{role || "reviewer"}</p>
          </div>
          <button
            type="button"
            onClick={onLogout}
            className="btn-ghost h-8 w-8 shrink-0 px-0"
            title="Sign out"
            aria-label="Sign out"
          >
            <LogOut className="h-4 w-4" />
          </button>
        </div>
      </div>
    </div>
  );
}

export default function AdminShell({
  token,
  role,
  name,
  email,
  tab,
  onNavigate,
  onOpenEmergency,
  criticalItems,
  alertRefreshSignal,
  onOpenGuard,
  theme,
  onToggleTheme,
  onRefresh,
  loading,
  connected,
  lastUpdated,
  onOpenPalette,
  onLogout,
  autopilotArmed,
  children,
}: {
  token: string;
  role: string;
  name?: string;
  email?: string;
  tab: TabId;
  onNavigate: (tab: TabId) => void;
  onOpenEmergency: () => void;
  criticalItems: CriticalItem[];
  alertRefreshSignal?: number;
  onOpenGuard?: (deviceId: string) => void;
  theme: "light" | "dark";
  onToggleTheme: () => void;
  onRefresh: () => void;
  loading: boolean;
  connected: boolean;
  lastUpdated?: string;
  onOpenPalette: () => void;
  onLogout: () => void;
  autopilotArmed?: boolean;
  children: React.ReactNode;
}) {
  const [mobileOpen, setMobileOpen] = useState(false);
  const criticalCount = criticalItems.length;
  const firstNames = criticalItems
    .slice(0, 2)
    .map((item) => `${item.deviceLabel}${item.kind === "emergency" ? ` — ${item.title}` : ""}`)
    .join(" • ");

  useEffect(() => {
    if (!mobileOpen) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") setMobileOpen(false);
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [mobileOpen]);

  return (
    <div className="min-h-screen text-ink">
      <aside className="fixed inset-y-0 left-0 z-40 hidden w-[264px] border-r border-line bg-surface lg:block">
        <Sidebar
          role={role}
          name={name}
          email={email}
          tab={tab}
          onNavigate={onNavigate}
          onLogout={onLogout}
        />
      </aside>

      {mobileOpen && (
        <div className="fixed inset-0 z-[1050] lg:hidden">
          <button
            type="button"
            aria-label="Close navigation"
            className="absolute inset-0 bg-ink/40 backdrop-blur-sm"
            onClick={() => setMobileOpen(false)}
          />
          <div className="relative h-full w-[min(19rem,88vw)] border-r border-line bg-surface shadow-float animate-slide-in">
            <Sidebar
              role={role}
              name={name}
              email={email}
              tab={tab}
              onNavigate={onNavigate}
              onLogout={onLogout}
              onClose={() => setMobileOpen(false)}
            />
          </div>
        </div>
      )}

      <div className="flex min-h-screen flex-col lg:pl-[264px]">
        <header className="sticky top-0 z-30 border-b border-line bg-canvas/95 backdrop-blur-strong">
          <div className="flex min-h-[64px] flex-wrap items-center justify-between gap-3 px-4 py-3 md:px-6">
            <div className="flex min-w-0 items-center gap-3">
              <button
                type="button"
                onClick={() => setMobileOpen(true)}
                className="btn-ghost h-9 w-9 px-0 lg:hidden"
                aria-label="Open navigation"
              >
                <Menu className="h-5 w-5" />
              </button>
              <div className="min-w-0">
                <div className="flex items-center gap-2">
                  <h2 className="truncate text-base font-semibold text-ink">{tabLabel(tab)}</h2>
                  {criticalCount > 0 && (
                    <button
                      type="button"
                      onClick={onOpenEmergency}
                      className="inline-flex items-center gap-1 rounded-full border border-danger/25 bg-danger-soft px-2 py-0.5 text-xs font-semibold text-danger-fg"
                    >
                      <span className="h-1.5 w-1.5 rounded-full bg-danger" />
                      {criticalCount}
                    </button>
                  )}
                </div>
                <p className="hidden truncate text-xs text-muted sm:block">{tabDescription(tab)}</p>
              </div>
            </div>

            <div className="flex flex-wrap items-center justify-end gap-1.5">
              {autopilotArmed && (
                <button
                  type="button"
                  onClick={() => onNavigate("automation")}
                  className="hidden items-center gap-1.5 rounded-full border border-brand/20 bg-brand-soft px-2.5 py-1 text-xs font-medium text-brand-strong sm:flex"
                  title="AI autopilot is on duty"
                >
                  <Sparkles className="h-3.5 w-3.5" />
                  Autopilot on duty
                </button>
              )}
              <span
                className="hidden items-center gap-1.5 rounded-full border border-line bg-surface px-2.5 py-1 text-xs text-muted md:flex"
                title={lastUpdated ? `Last refreshed ${lastUpdated}` : "Connecting to backend"}
              >
                <span
                  className={classNames(
                    "h-1.5 w-1.5 rounded-full",
                    connected ? "bg-success" : "bg-warning"
                  )}
                />
                {connected ? "Live" : "Connecting"}
              </span>
              <button
                type="button"
                onClick={onOpenPalette}
                className="btn-ghost h-9 gap-1.5 px-2.5"
                aria-label="Search everything"
              >
                <Search className="h-4 w-4" />
                <span className="hidden text-xs xl:inline">Search</span>
                <kbd className="hidden rounded border border-line bg-subtle px-1.5 py-0.5 font-mono text-xs text-muted xl:inline">
                  Ctrl K
                </kbd>
              </button>
              <AlertBox
                token={token}
                refreshSignal={alertRefreshSignal}
                onOpenGuard={onOpenGuard}
              />
              <button
                type="button"
                onClick={onToggleTheme}
                className="btn-ghost h-9 w-9 px-0"
                aria-label={theme === "dark" ? "Switch to light theme" : "Switch to dark theme"}
                title={theme === "dark" ? "Switch to light theme" : "Switch to dark theme"}
              >
                {theme === "dark" ? <Sun className="h-4 w-4" /> : <Moon className="h-4 w-4" />}
              </button>
              <button
                type="button"
                onClick={onRefresh}
                disabled={loading}
                className="btn-soft h-9 px-3"
              >
                <RefreshCw className={classNames("h-4 w-4", loading && "animate-spin")} />
                <span className="hidden sm:inline">{loading ? "Refreshing" : "Refresh"}</span>
              </button>
            </div>
          </div>

          {criticalCount > 0 && (
            <div className="px-4 pb-3 md:px-6">
              <div className="emergency-ribbon flex flex-wrap items-center justify-between gap-3 rounded-xl px-4 py-2.5">
                <div className="flex min-w-0 items-center gap-3">
                  <span className="relative flex h-3 w-3 shrink-0">
                    <span className="absolute inline-flex h-full w-full rounded-full bg-danger/40" />
                    <span className="relative inline-flex h-3 w-3 rounded-full bg-danger emergency-dot" />
                  </span>
                  <div className="min-w-0">
                    <p className="text-sm font-semibold">
                      {criticalCount} active {criticalCount === 1 ? "critical item" : "critical items"}
                    </p>
                    <p className="truncate text-xs opacity-85">{firstNames}</p>
                  </div>
                </div>
                <div className="flex items-center gap-2">
                  <span className="hidden text-xs opacity-75 sm:inline">
                    {criticalItems[0]?.occurredAt
                      ? `oldest active ${elapsedLabel(criticalItems[0].occurredAt)}`
                      : "needs operator review"}
                  </span>
                  <button
                    type="button"
                    onClick={onOpenEmergency}
                    className="btn-danger-soft border-danger/35 bg-surface/75"
                  >
                    Open response
                  </button>
                </div>
              </div>
            </div>
          )}
        </header>

        <main className="flex-1 px-4 py-5 md:px-6 md:py-6">
          <div className="mx-auto w-full max-w-[1600px]">{children}</div>
        </main>
      </div>
    </div>
  );
}
