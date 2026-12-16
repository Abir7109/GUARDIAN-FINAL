# Guardian AI Admin Console — UI Redesign Plan

Status: IMPLEMENTED - deployed and locally validated  
Created: 2026-12-16  
Owner: Guardian AI engineering

This document is the authoritative plan and implementation log for the admin
console redesign. No UI code changes are made until the phases below are
recorded; each completed phase is logged with exact files and verification.

## 1. Objective

Rebuild the Guardian AI admin console into a calm, immediately understandable
operations tool. An administrator returning after a device has been locked down
must see that event within seconds, understand what happened, and act without
hunting through dense text or duplicate screens.

The redesign must:

1. Make active emergencies and device lockdowns unmissable on every view.
2. Provide immediate, safe actions from the alert itself (unlock, stop siren,
   location ping, check-in, case file, live map).
3. Replace the overloaded multi-dashboard experience with one clear operations
   home and focused workspaces.
4. Preserve every existing admin capability and permission boundary.
5. Raise readability: no 9–10px operational text, consistent status colors,
   proper light/dark themes, responsive layouts, and keyboard-accessible
   dialogs.
6. Remove unsafe demo-data fallbacks from operational emergency/AI surfaces.
7. Keep backend contracts unchanged in this iteration; use existing audited
   APIs and add no new production dependencies.

## 2. Audit Findings That Drive the Redesign

### Frontend

- `dashboard/src/app/page.tsx` is a 5,233-line client monolith that owns auth,
  polling, all form state, and all 13 tab views.
- Three competing operational dashboards exist:
  - `OverviewDashboard.tsx` (1,765 lines): chart-heavy wall with synthetic
    "AI requests" sparkline and opaque composite scores.
  - `CommandCenter.tsx` (1,047 lines): another AI briefing, queue, readiness,
    and fleet-risk surface.
  - `EmergencyMode.tsx` (2,287 lines): fixed bottom bar, alert modal, and a
    separate dark lockdown console, including a duplicate mini-map.
- Emergency data is surfaced in five places (Overwatch card, CommandCenter
  banner, EmergencyMode bar/modal/console, Live map cards, page banner) with
  different visuals and priorities.
- `EmergencyMode` and `IncidentAgentDossier` silently substitute fixed demo
  facts (Redmi device, Mirpur 10, 37% battery, 85/100 readiness) when an AI
  request fails. This is unsafe for real operations.
- Sidebar navigation hides several tabs behind a collapsed icon rail; labels
  and active states are subtle. On mobile, 13 chips overflow horizontally.
- Typography is very dense (9–11px labels), with hard-coded light colors that
  break in dark mode and inconsistent overlay z-index ordering.
- Reviewers see admin-only tabs that only say "Admin role required", while
  destructive actions use `window.prompt`/`window.confirm`.
- Autopilot automatically cycles the active tab every few seconds, taking
  navigation away from the admin, while `AutopilotHUD` and `AutopilotPanel`
  poll the same endpoint separately.

### Backend / device constraints

- Existing admin APIs already provide everything needed for this UI:
  `/admin/dashboard`, `/admin/incidents`, incident review, `/admin/guard/devices`,
  `/admin/guard/events`, `/admin/guard/live-map`, `/admin/guard/commands`
  (create/cancel/list), `/admin/case-files`, case-file detail/regenerate,
  `/admin/users`, `/admin/knowledge`, `/admin/ai-monitoring`, `/admin/audit-logs`,
  `/admin/app/*`, `/admin/notifications/*`, `/admin/usage/overview`,
  `/admin/gd-intake/*`, `/admin/autopilot/*`, and AI endpoints.
- Commands are asynchronous: FCM wakes the device when configured; otherwise
  the device picks commands up on its next telemetry sync (up to the configured
  command poll interval). The UI must stay honest about delivery status.
- Device `lockdown_active` is persisted by heartbeat; active emergencies are
  derived from recent Guard events and sentinel incident statuses. Combining
  both gives late-arriving admins a reliable warning even after the 30-minute
  event window or across offline devices.
- Admin-only boundaries must remain: remote lockdown/unlock/stop siren/location
  ping/sync, user management, app control, notifications, autopilot, GD
  finalization, case-file regeneration, knowledge writes, and device/user
  deletion.

## 3. Design Direction

### Principles

- **Calm by default, loud when needed.** Neutral warm-canvas and forest-green
  brand surfaces for normal work; red reserved strictly for active danger.
- **One screen, one job.** Operations answers "what needs me now?"; each
  workspace owns one domain.
- **Progressive disclosure.** Dense details live in drawers, expandable
  sections, or focused detail panes. Cards show status, identity, and the one
  next action.
- **Honest status.** Never fabricate operational data. Missing/stale values
  are shown as "Unknown", "No location yet", or "Not provided". AI output is
  clearly labelled with provider and fallback state.
- **Fast safe actions.** Emergency actions are one click away, prefill a
  sensible audit reason, still require explicit confirmation, and show the
  resulting command status.
- **Accessible by default.** Minimum 12px labels, 14px body, 16px headings;
  semantic buttons, focus rings, Escape-to-close modals, labelled fields,
  keyboard-operable drawers, and reduced-motion support.

### Visual system

- Replace the WebGL gradient background with a fast CSS canvas and subtle
  radial wash.
- Tokens (RGB channels for Tailwind alpha support):
  - Canvas, surface, subtle surface, border, ink, muted ink.
  - Brand forest green + strong/soft/fg variants.
  - Semantic danger, warning, success, info with soft backgrounds and
    foreground colors.
- Light and dark themes are both first-class. Theme is applied before hydation
  via an inline head script; default remains light.
- Shared primitives: `panel`, `field`, `btn-primary`, `btn-secondary`,
  `btn-soft`, `btn-danger`, `btn-danger-soft`, `btn-ghost`, status `badge`,
  modal/drawer shell, empty state, section heading.
- Typography: system sans stack; tabular numbers for metrics; no text below
  12px for actionable or operational content.

### Information architecture

Sidebar groups (desktop fixed 264px; mobile slide-over drawer):

- **Operate**
  - Operations (home, replaces Overview + Command Center as the landing view)
  - Incidents
  - Guard fleet
  - Live map
- **Investigate**
  - Case files
  - GD intake
  - Device logs
- **Automate**
  - Autopilot
- **Administration**
  - Users & roles (admin)
  - App control (admin)
  - Knowledge base (reviewer read; admin write)
  - AI health (reviewer read)
  - Audit log (reviewer read)

Hidden admin-only items are removed for reviewers instead of showing denied
pages.

### Emergency system

1. **Critical snapshot** combines:
   - active emergencies from `/admin/guard/live-map`;
   - all devices with `lockdown_active` not already represented as an
     emergency (including offline devices that last reported lockdown).
2. **Persistent emergency ribbon** stays under the top bar on every view while
   any critical item exists: pulsing indicator, count, device/incident names,
   elapsed time, and "Open response" button.
3. **Automatic one-time response open**: on first load per browser session, if
   critical items exist, the Emergency Response drawer opens automatically so
   an admin entering later cannot miss a lockdown. Closing it keeps the ribbon.
4. **Emergency Response drawer** lists every critical item with tabs/sections:
   - incident title, device, owner, elapsed time, case-file status, note;
   - admin actions: Unlock device (`end_lockdown`), Stop siren (`stop_siren`),
     Engage lockdown when not active, Location ping, Sync now;
   - reviewer actions: Check-in;
   - navigation: Open case file, Incident details, Guard device, Live map;
   - admin emergency-contact reveal (`call-intent` audit), then explicit
     `tel:` action. No automatic call, SMS, or unlock.
5. All actions route through one shared command confirmation dialog with a
   prefilled but editable reason, expiry, delivery warning, and audit notice.
6. After queueing, show a global toast with command status and refresh command
   history.

## 4. Phase Plan

### Phase 1 — Design system, shell, and authentication

Files:

- `dashboard/tailwind.config.ts`
- `dashboard/src/app/globals.css`
- `dashboard/src/app/layout.tsx`
- `dashboard/src/lib/navigation.ts`
- `dashboard/src/lib/admin-ui.ts`
- `dashboard/src/components/admin/AdminShell.tsx`
- `dashboard/src/components/admin/ui.tsx`
- `dashboard/src/app/page.tsx` (auth + shell + data bootstrap)

Work:

- Define light/dark tokens and shared component classes.
- Add pre-hydration theme script and metadata.
- Build grouped sidebar, mobile drawer, sticky top bar, emergency ribbon, and
  toast stack.
- Redesign login into a clear two-panel sign-in screen with brand context and
  no WebGL dependency.
- Replace `window.prompt`/`window.confirm` flows with accessible modal components.

Exit criteria:

- Both themes render without hard-coded light-only text/backgrounds.
- Sidebar groups and admin/reviewer filtering work.
- Login, session restore, token refresh, and logout work in production build.
- Emergency ribbon renders on every view and opens response drawer.

### Phase 2 — Emergency response and shared command flow

Files:

- `dashboard/src/components/admin/EmergencyResponse.tsx`
- `dashboard/src/components/admin/CommandDialog.tsx`
- `dashboard/src/lib/admin-ui.ts`

Work:

- Derive critical items from live map + device lockdown state.
- Build Emergency Response drawer with item switching, detail facts, navigation,
  contact reveal, and action buttons.
- Build shared command dialog: command descriptions, reason validation,
  expiry, delivery timing, explicit confirmation, API call, error handling.
- Remove demo-fixture usage from all rendered operational surfaces.
- Auto-open response drawer once per session when critical items exist.

Exit criteria:

- Lockdown device with no recent emergency still produces ribbon + drawer.
- Admin can queue unlock/stop-siren/location-ping from drawer.
- Reviewer sees only permitted actions and no admin secrets.
- Every command appears in command history with reason and status.

### Phase 3 — Operations home

Files:

- `dashboard/src/components/admin/OperationsHome.tsx`

Sections:

1. Page heading + live timestamp.
2. Large emergency summary panel when critical items exist.
3. Four KPI cards: active emergencies, lockdown devices, devices online,
   unresolved incidents/awaiting review.
4. "Needs attention" priority queue combining emergencies, lockdowns, active
   incidents, review items, stale armed devices, and failed commands, with
   severity, reason, age, and direct action link.
5. Fleet snapshot list (lockdown first, then offline armed/stale, then online)
   with quick "View fleet" and device deep links.
6. Recent incidents table with status, category, device, age, case-file badge.
7. AI briefing card on demand (`/admin/ai/briefing`) with real error state and
   provider/fallback metadata; no fake values.
8. Recent activity feed from dashboard `recent_activity`.

Exit criteria:

- Operations is the default landing view and answers "what needs me now?" in
  one screen.
- No synthetic chart data or fabricated scores.
- Empty state is calm and actionable.

### Phase 4 — Incidents workspace

Files:

- `dashboard/src/components/admin/IncidentsView.tsx`

Work:

- Clean searchable/filterable incident list and sticky detail pane.
- Detail shows title, status, category, device, age, missing fields, AI summary,
  and review form with allowed transitions.
- AI readiness (`/ai/assess/{id}`), AI summary (`/ai/summarise`), and new
  no-demo AI dossier panel (`/ai/incident-agent`) with summary, readiness,
  next actions, draft, citations, tool trace, and clear error/retry.
- Open case file and case-file generation path preserved.
- Deep-link from operations/emergency/palette selects the incident.

Exit criteria:

- Review decisions still enforce valid transitions and require notes.
- No demo fallback; failed AI requests show real errors.
- Reviewers and admins retain identical review permissions.

### Phase 5 — Guard fleet workspace

Files:

- `dashboard/src/components/admin/GuardFleetView.tsx`

Work:

- Header summary + segmented filters (All, Lockdown, Online, Armed, Offline) +
  search.
- This workspace uses three sub-tabs: Devices, Commands, Events.
- Device cards show identity, state, owner, last seen, battery, location
  freshness, protection readiness, and context-aware actions.
- Selecting a device opens a right-side detail drawer with telemetry,
  identifiers, protection controls, emergency contact summary, recent device
  events, and all admin/reviewer actions.
- Lockdown cards expose Unlock and Stop siren immediately.
- Commands sub-tab shows history with status filter, reason, delivery timeline,
  cancel action, and "New command".
- Events sub-tab shows searchable/filterable Guard event stream with severity
  indicators and coordinates.
- Destructive delete requires typed/modal confirmation explaining owner purge.

Exit criteria:

- All existing device actions and command history are preserved.
- Actions route through shared CommandDialog and audit reasons.
- No action crowd on collapsed cards; details live in the drawer.

### Phase 6 — Live map and case files

Files:

- `dashboard/src/components/admin/MapView.tsx`
- `dashboard/src/components/admin/CaseFilesView.tsx`
- `dashboard/src/components/LiveGuardMap.tsx` (styling alignment)

Work:

- Full-height map view with emergency list, filtered device list, map refresh,
  and link to Emergency Response.
- Align Leaflet container/popups with design tokens.
- Case files: clean list + detail with search/status filter, case status,
  missing information, coordinates/map link, draft source/version, full draft,
  timeline, filing pack, PDF download, copy GD, Online GD link, refresh, and
  admin regenerate.
- Preserve token-scoped behavior and official-GD disclaimer prominence.

Exit criteria:

- Emergency markers and lockdown devices remain distinguishable.
- Case-file actions work for reviewer/admin; regenerate is admin-only.

### Phase 7 — Supporting workspaces

Files:

- `dashboard/src/components/admin/GdIntakeView.tsx`
- `dashboard/src/components/admin/UsersView.tsx`
- `dashboard/src/components/admin/AppControlView.tsx`
- `dashboard/src/components/admin/KnowledgeView.tsx`
- `dashboard/src/components/admin/MonitoringView.tsx`
- `dashboard/src/components/admin/AuditView.tsx`
- `dashboard/src/components/admin/AutomationView.tsx`
- `dashboard/src/components/DeviceLogs.tsx` (restyle)
- `dashboard/src/components/CommandPalette.tsx` (rewrite)
- `dashboard/src/components/AiCopilot.tsx` (restyle)
- `dashboard/src/components/TrustVerification.tsx` (restyle)

Work:

- **GD intake**: two-pane submissions/links/attachments/messages/detail, admin
  resend/revoke/finalize/resend-final actions, clear status badges.
- **Users**: searchable table, role editing, block modal requiring reason,
  unblock, destructive delete modal; admin only.
- **App control**: sub-tabs Overview/Messages/Releases/Settings; preserve
  usage charts, messaging composer/preview/recent batches + unsend, release
  publish/activate/force update, remote config form.
- **Knowledge**: source cards with active/disabled state; admin add/reindex/
  toggle.
- **AI health**: clear provider status, AI stats, ML status, feature/provider
  breakdowns, recent interactions table.
- **Audit**: searchable/filterable activity log with readable details.
- **Autopilot**: single view replacing duplicate HUD+panel; arm/disarm, status,
  budgets, toggles, schedule/provider settings, activity feed. Remove forced
  tab cycling from the UI so the admin keeps navigation control.
- **Device logs**: align filters, table, copy/clear actions with tokens.
- **Command palette**: full navigation coverage, record deep links, grouped
  results, highlighting, Escape/focus handling, above modals or consistent
  stack.
- **Copilot**: token-styled panel, positioned clear of drawers/banners, no
  demo data.
- **Trust verification**: readable, semantically colored verification card.

Exit criteria:

- Every legacy capability is reachable from the new navigation.
- Admin-only features are hidden/denied appropriately for reviewers.
- Responsive layouts work at mobile, tablet, and desktop widths.

### Phase 8 — Cleanup, verification, and release

Work:

- Delete or retire unused legacy monolith views and `demoFixtures.ts` once no
  longer imported: `OverviewDashboard.tsx`, `CommandCenter.tsx`,
  `EmergencyMode.tsx`, `AutopilotHUD.tsx`, `AutopilotPanel.tsx`,
  `IncidentAgentDossier.tsx`, `ui/animated-gradient.tsx`,
  `ui/notched-project-card.tsx`.
- Remove dead CSS and unused imports.
- Run `npm run build` in `dashboard` and fix all type/build errors.
- Run backend tests (`python -m pytest backend/app/tests/test_guardian_backend.py -q`)
  to confirm no accidental API changes.
- Verify login, emergency auto-open, emergency ribbon, command queue, incident
  review, guard fleet actions, case file PDF link, GD intake, users block,
  app control, automation, map, logs, palette, copilot, and theme persistence
  in the production build.
- Commit with a concise message, push `main` to both `render` and `final`,
  trigger both Render deploy hooks from `render-deploy-hooks.local`, and verify
  production dashboard 200 and API `/health` 200.
- Record final deployment status and commit IDs in this plan.

## 5. Permission Matrix (Must Be Preserved)

| Capability | Reviewer | Admin |
|---|---|---|
| View operations, incidents, guard fleet, map, case files, events, commands, GD intake, knowledge, AI health, audit | Yes | Yes |
| Queue `request_checkin` | Yes | Yes |
| Queue location ping, sync, lockdown, unlock, stop siren | No | Yes |
| Review incident statuses/notes | Yes | Yes |
| Regenerate case file | No | Yes |
| GD resend/revoke/finalize/resend-final | No | Yes |
| Users list/role/block/unblock/delete | No | Yes |
| App releases/config/messages/unsend, usage | No | Yes |
| Knowledge add/toggle/reindex | No | Yes |
| Autopilot settings/arm/disarm | No | Yes |
| Emergency contact reveal/call-intent | No | Yes |
| Submit command reason | Required | Required |

## 6. Data and Polling Contract

- Initial load (all roles): `/admin/dashboard`, `/admin/incidents`,
  `/admin/guard/devices`, `/admin/guard/events?limit=100`,
  `/admin/guard/live-map`, `/admin/guard/commands?limit=50`,
  `/admin/case-files?limit=200`, `/admin/knowledge`, `/admin/ai-monitoring`,
  `/admin/audit-logs`.
- Initial load (admin only, failures tolerated): `/admin/users`,
  `/admin/app/config`.
- Every 12s while document is visible: live map, devices, incidents, case files,
  commands. Immediate poll on tab becoming visible.
- Manual refresh reloads all data and reports errors via banner/toast.
- Workspace-specific data (AI briefing, AI dossier, GD submission detail,
  app control lists, autopilot status) is fetched when its view/action is used.
- If an optional endpoint fails, retain last known data and show a non-blocking
  warning; do not blank the console.
- No polling of unused endpoints when hidden.

## 7. Acceptance Criteria

1. A device with `lockdown_active=true` triggers a red emergency ribbon on
   login, even with no recent Guard event, and the response drawer auto-opens
   once per session.
2. Admin can unlock a locked device, stop its siren, or request a location ping
   from the emergency context in at most three interactions, with a reason and
   confirmation.
3. Operations landing view shows emergency/lockdown counts, priority actions,
   fleet snapshot, recent incidents, AI briefing on demand, and recent activity
   without charts fabricated from absent data.
4. All 13 legacy functional areas remain accessible: operations, incidents,
   guard fleet, live map, case files, GD intake, device logs, users, app
   control, knowledge, AI health, audit, autopilot, plus global search and
   copilot.
5. No 9px operational text; body copy is 13–14px minimum; labels at least 11px
   (prefer 12px) with strong contrast in both themes.
6. No demo fixture can appear as live emergency or incident data.
7. `npm run build` passes; backend test suite remains green.
8. Production deploy succeeds and both Render services respond 200.

## 8. Implementation Log

(Entries are appended as phases are completed.)

### 2026-12-16 — Operations console implementation

- **Theme + primitives.** Added RGB semantic tokens and a light/dark theme
  system (`guardian-theme`, default light, prehydrated in `layout.tsx`), plus
  semantic Tailwind colors. Added shared `components/admin/ui.tsx` primitives
  (spinner, page header, section heading, badges, stat cards, empty state,
  progress, modal, drawer, confirm dialog, toast stack).
- **Single console.** Replaced the old landing shell with an operations-first
  `page.tsx` that owns auth, refresh-token rotation, development auto-login,
  12-second polling, theme persistence, autopilot status, critical items, and
  tab routing. Retired the competing AiCopilot, AutopilotHUD, AutopilotPanel,
  CommandCenter, root CommandPalette, EmergencyMode, IncidentAgentDossier,
  OverviewDashboard, and demo-fixture fallbacks; legacy ornamental UI
  components were removed. All 13 role-aware tabs now live in one shell with
  search, command palette, and consistent navigation.
- **Emergency visibility.** Critical items merge persisted `lockdown_active`
  devices with live-map emergencies and active incidents. A persistent ribbon
  appears on every view, and the Emergency Response drawer opens once per
  browser session after critical items load. The drawer has a consolidated
  immediate-action panel (release/engage lockdown, stop siren, location ping,
  check-in, sync) with role gating, and links to the live map, guard, incident,
  and case file.
- **Audited commands.** All commands go through one shared `CommandDialog`
  (editable reason, expiry, review step, honest delivery notice) and produce
  audit entries. Reviewer/admin permissions are enforced in the UI:
  check-in for reviewers; lockdown, siren, sync, location, and account/app
  controls for admins only.
- **Workspaces.** Built Operations home, Incidents + dossier, Guard, Live map,
  Case files, GD intake, Logs, Automation, Users, App control, Knowledge,
  Monitoring, and Audit views. Backend review transitions match
  `REVIEWER_DECISION_TRANSITIONS` exactly; AI surfaces show evidence limits
  and never fabricate data. Restyled the reused Trust verification, Live guard
  map, and Device logs components to the new tokens.
- **Readability.** Removed all 10px/11px operational text from dashboard
  components; labels and meta text now use at least 12px. Replaced remaining
  gray/white/slate legacy classes with semantic tokens.
- **Validation.** `npm run build` (Next.js 15.5.29) compiles successfully;
  `/` is 188 kB with 290 kB first-load JS. Backend suite:
  `python -m pytest backend/app/tests/test_guardian_backend.py -q` → 43 passed.
- **Deployment.** Pushed commit `ae0bc28` to the `render` and `final` remotes,
  triggered both Render deploy hooks (dashboard deploy `dep-dch56rgm7kps73bl23f0`,
  API deploy `dep-dch56rutlv9c7381qdpg`), and verified production:
  dashboard serves the new build (`/_next/static/css/e7a9b2ef2501b202.css`,
  page chunk contains the emergency auto-open key and Immediate actions),
  API `/health` returns 200, and OpenAPI exposes 106 paths.
- **Outstanding external checks.** Production admin credentials, TextBee/FCM
  configuration, database migration state, and the manual device end-to-end
  checklist must be verified against the deployed environment; the redesign
  itself is implemented, deployed, and validated.

### 2026-12-16 — Reliability hardening pass

- **Data layer.** Full refreshes now use a monotonic sequence guard so slower
  responses cannot overwrite newer data; per-endpoint failures keep the last
  known values instead of wiping cards to empty arrays. Partial failures show a
  Retry banner; total operational failure shows a blocking error.
- **Polling.** Core polling is single-flight, pauses while the command palette
  or command dialog is open, skips hidden tabs, and reconciles the selected
  device when it disappears. Two consecutive poll failures show a delayed-data
  banner that clears on recovery; returning to the tab triggers a full refresh.
- **Session handling.** Refresh-token failures now dispatch a session-expired
  event; the console clears state, storage, and open overlays and returns to
  sign-in with an explanation. Login is guarded against double submission.
- **Form/state safety.** App-control config edits are no longer overwritten by
  polling and show an Unsaved changes marker; the usage window no longer resets.
  Incident review notes survive status refreshes. Case files, GD intake,
  emergency briefs/contact reveals, and command dialogs guard against stale
  responses and removed devices. Dialogs trap focus, prefer input focus, and
  block closing while an action is busy.
- **Map.** Live map markers rebuild only when device/emergency data changes, so
  open popups survive polling; scroll-wheel zoom is disabled to avoid trapping
  page scroll.
- **Validation.** `npm run build` (Next.js 15.5.29) passes; `/` is 189 kB with
  292 kB first-load JS. Backend suite: 43 passed.
- **Deployment.** Committed `94749e4` and pushed to the `render` and `final`
  remotes; triggered both Render hooks (dashboard deploy
  `dep-dch5ov1ksfps738joq7g`, API deploy `dep-dch5ous0916s73a24tr0`).
  Production serves page chunk `page-4ffca44bab9204c6.js` with the delayed-data
  and partial-refresh markers, API `/health` returns 200, and OpenAPI exposes
  106 paths.

### 2026-12-16 — Admin users and device-log modernization

- **Users.** Added account statistics, a responsive user table, explicit
  activity/block/delete actions, and a per-user activity drawer backed by
  `GET /admin/users/{id}/usage` (7/30/90-day windows, sessions, screen views,
  events, devices, top screens, and recent events). The drawer guards against
  stale responses, retries failed loads, and keeps role/block/delete
  confirmations intact. Self-role and self-delete controls remain disabled.
- **Device logs.** Replaced the raw log table with a live tester console:
  pause/resume, copy, refresh, stored-log clearing with confirmation, level
  pills with live counts, tester/device/tag filters, connection status, buffer
  count, expandable metadata, and explicit empty/error guidance. Existing
  polling, cursor, 1,500-entry buffer, and `/diagnostics/logs` behavior are
  unchanged.
- **Interaction and layout fixes.** Modals and drawers now render through a
  portal so fixed overlays cover the full viewport even inside animated
  workspaces. Restored icon-only button padding, search-field icon insets, and
  auto-width filter fields that Tailwind utility precedence had overridden.
  Tab changes now reset scroll position. Added a dashboard favicon to remove
  the remaining 404 request.
- **Local verification.** The local SQLite schema was stale and admin reads
  returned 500s; upgraded it with `python -m alembic -c backend\alembic.ini
  upgrade head` (migrations 008–010; 010 is the latest). All 17 read-only admin
  endpoints then returned 200, including user usage. Playwright checks on a
  fresh production build at 1440px and 390px covered Users, the activity drawer
  on desktop and mobile, and Device logs in light and dark themes: no page
  errors, no horizontal overflow, and no 404s. Demo users currently report zero
  sessions/events while device metadata remains visible.
- **Validation.** `npx tsc --noEmit` passes; `npm run build` passes with `/` at
  191 kB and 294 kB first-load JS; backend suite remains 43 passed.
- **Deployment.** Committed `cb2c3d1` and pushed to the `render` and `final`
  remotes; triggered both Render hooks (both returned 200). Production serves
  page chunk `page-69308a0e1f86fb0d.js` and CSS
  `e970f6fdde2fb58b.css`; the chunk includes Top screens, Clear stored, and
  the user-usage request path, `/icon.svg` returns 200 and is linked from the
  document head, and API `/health` returns 200.
