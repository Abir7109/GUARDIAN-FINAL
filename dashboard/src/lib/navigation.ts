export type TabId =
  | "operations"
  | "incidents"
  | "guard"
  | "map"
  | "casefiles"
  | "gdintake"
  | "logs"
  | "automation"
  | "users"
  | "appcontrol"
  | "knowledge"
  | "monitoring"
  | "aipipeline"
  | "audit";

export type NavIcon =
  | "activity"
  | "incident"
  | "device"
  | "map"
  | "casefile"
  | "intake"
  | "logs"
  | "automation"
  | "users"
  | "appcontrol"
  | "knowledge"
  | "monitoring"
  | "pipeline"
  | "audit";

export type NavItem = {
  id: TabId;
  label: string;
  shortLabel: string;
  icon: NavIcon;
  adminOnly?: boolean;
  description: string;
};

export type NavGroup = {
  id: "operate" | "investigate" | "automate" | "admin";
  label: string;
  items: NavItem[];
};

export const NAV_GROUPS: NavGroup[] = [
  {
    id: "operate",
    label: "Operate",
    items: [
      {
        id: "operations",
        label: "Operations",
        shortLabel: "Operations",
        icon: "activity",
        description: "What needs attention now",
      },
      {
        id: "incidents",
        label: "Incidents",
        shortLabel: "Incidents",
        icon: "incident",
        description: "Review and triage incident reports",
      },
      {
        id: "guard",
        label: "Guard fleet",
        shortLabel: "Fleet",
        icon: "device",
        description: "Devices, protection controls, commands",
      },
      {
        id: "map",
        label: "Live map",
        shortLabel: "Map",
        icon: "map",
        description: "Latest device and emergency locations",
      },
    ],
  },
  {
    id: "investigate",
    label: "Investigate",
    items: [
      {
        id: "casefiles",
        label: "Case files",
        shortLabel: "Case files",
        icon: "casefile",
        description: "GD drafts, filing packs, and timelines",
      },
      {
        id: "gdintake",
        label: "GD intake",
        shortLabel: "Intake",
        icon: "intake",
        description: "Reporter submissions and delivery state",
      },
      {
        id: "logs",
        label: "Device logs",
        shortLabel: "Logs",
        icon: "logs",
        description: "Live tester diagnostics",
      },
    ],
  },
  {
    id: "automate",
    label: "Automate",
    items: [
      {
        id: "automation",
        label: "AI autopilot",
        shortLabel: "Autopilot",
        icon: "automation",
        adminOnly: true,
        description: "Watch mode, budgets, and activity",
      },
    ],
  },
  {
    id: "admin",
    label: "Administration",
    items: [
      {
        id: "users",
        label: "Users & roles",
        shortLabel: "Users",
        icon: "users",
        adminOnly: true,
        description: "Accounts, roles, and access",
      },
      {
        id: "appcontrol",
        label: "App control",
        shortLabel: "App control",
        icon: "appcontrol",
        adminOnly: true,
        description: "Releases, messages, config, usage",
      },
      {
        id: "knowledge",
        label: "Knowledge base",
        shortLabel: "Knowledge",
        icon: "knowledge",
        description: "Verified sources for grounded AI",
      },
      {
        id: "monitoring",
        label: "AI health",
        shortLabel: "AI health",
        icon: "monitoring",
        description: "Providers, ML, and AI interactions",
      },
      {
        id: "aipipeline",
        label: "AI pipeline",
        shortLabel: "Pipeline",
        icon: "pipeline",
        description: "Animated map of how AI handles every request",
      },
      {
        id: "audit",
        label: "Audit log",
        shortLabel: "Audit",
        icon: "audit",
        description: "Security and administrator activity",
      },
    ],
  },
];

export const ALL_NAV_ITEMS = NAV_GROUPS.flatMap((group) => group.items);

export function isAdminRole(role?: string | null): boolean {
  return role === "admin" || role === "super_admin";
}

export function canAccessDashboard(role?: string | null): boolean {
  return isAdminRole(role) || role === "operator" || role === "reviewer";
}

export function canAccessTab(tab: TabId, role?: string | null): boolean {
  const item = ALL_NAV_ITEMS.find((entry) => entry.id === tab);
  if (!item) return false;
  return !item.adminOnly || isAdminRole(role);
}

export function navigationForRole(role?: string | null): NavGroup[] {
  return NAV_GROUPS.map((group) => ({
    ...group,
    items: group.items.filter((item) => !item.adminOnly || isAdminRole(role)),
  })).filter((group) => group.items.length > 0);
}

export function tabLabel(tab: TabId): string {
  return ALL_NAV_ITEMS.find((item) => item.id === tab)?.label ?? "Operations";
}

export function tabDescription(tab: TabId): string {
  return ALL_NAV_ITEMS.find((item) => item.id === tab)?.description ?? "";
}
