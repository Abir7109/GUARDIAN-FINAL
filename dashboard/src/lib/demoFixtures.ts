import type {
  AICitation,
  EmergencyBriefResponse,
  IncidentAgentResponse,
  LiveMapEmergency,
} from "./api";

export const DEMO_FIXTURE_PROVIDER = "demo_fixture";

const VERIFIED_AT = "2026-11-16";

const DEMO_CITATIONS: AICitation[] = [
  {
    doc_id: "bd_999_emergency_02",
    title: "National Emergency Service 999 Official Guidance",
    publisher: "Bangladesh Police / National Emergency Service 999",
    source_url: "https://nhd.gov.bd/999",
    last_verified: VERIFIED_AT,
    score: 2.2048,
    excerpt:
      "999 is the toll-free 24/7 National Emergency Service of Bangladesh operated under Bangladesh Police, connecting callers to Police, Fire Service, and Ambulance support.",
  },
  {
    doc_id: "bd_online_gd_01",
    title: "Bangladesh Police Online GD (General Diary) Lost & Theft Filing Guide",
    publisher: "Bangladesh Police",
    source_url: "https://gd.police.gov.bd/",
    last_verified: VERIFIED_AT,
    score: 1.9831,
    excerpt:
      "To file an Online General Diary (GD) in Bangladesh for a lost or stolen mobile phone, visit the official Bangladesh Police Online GD portal (https://gd.police.gov.bd/).",
  },
  {
    doc_id: "btrc_neir_03",
    title: "BTRC & NEIR IMEI Verification and Handset Registration Guidance",
    publisher: "Bangladesh Telecommunication Regulatory Commission (BTRC)",
    source_url: "https://www.btrc.gov.bd/",
    last_verified: VERIFIED_AT,
    score: 1.6412,
    excerpt:
      "BTRC maintains the NEIR (National Equipment Identity Register) portal for handset registration status in Bangladesh. Provide the exact 15-digit IMEI and purchase receipt when filing a police GD.",
  },
  {
    doc_id: "bd_telecom_sim_06",
    title: "Bangladesh Mobile Operators SIM Blocking & Replacement Official Support",
    publisher: "Grameenphone / Robi / Banglalink / Teletalk Official Support",
    source_url: "https://www.grameenphone.com/personal/customer-service",
    last_verified: VERIFIED_AT,
    score: 1.5127,
    excerpt:
      "Block your SIM immediately after phone loss or theft to stop attackers from receiving SMS OTPs for banking, MFS, and social accounts. Operator care shortcodes: 121 from the same network.",
  },
];

function minutesAgo(minutes: number): string {
  return new Date(Date.now() - minutes * 60_000).toISOString();
}

export function buildDemoEmergencyBrief(
  emergency: LiveMapEmergency
): EmergencyBriefResponse {
  return {
    incident_id: emergency.incident_id,
    device_id: emergency.device_id,
    device_label: emergency.device_label || "Demo Redmi Note 14 Pro+",
    severity: "critical",
    confidence: "high",
    summary:
      "A Guard trigger and SIM change were recorded for a submitted snatching case. The phone is locked down but the last shared location is 14 minutes old, and the owner has not yet provided the NID copy, purchase invoice, or police station name.",
    bullets: [
      "Latest Guard signal: guard trigger (critical) 2m ago.",
      `Incident: ${emergency.title} — ${emergency.category.replace(/_/g, " ")} / ${emergency.status.replace(/_/g, " ")}.`,
      "Guard device: armed=true, lockdown=true, SIM=changed, battery=37%, last seen 45s ago.",
      "Location sharing is on; latest shared location is 14m old.",
      "Case file: on device draft; missing: NID copy, Purchase invoice, Police station name.",
    ],
    missing_information: ["NID copy", "Purchase invoice", "Police station name"],
    recommended_actions: [
      {
        key: "call_owner",
        title: "Call the owner now",
        detail:
          "Use the registered contact to confirm physical safety before sharing location or filing anything.",
        priority: "critical",
        timeframe: "immediately",
        requires_confirmation: true,
      },
      {
        key: "secure_sim",
        title: "Secure the SIM",
        detail:
          "Advise the owner to contact the mobile operator to block or reissue the SIM; verify identity first.",
        priority: "high",
        timeframe: "within 5 minutes",
        requires_confirmation: true,
      },
      {
        key: "treat_location_as_stale",
        title: "Treat the location as stale",
        detail:
          "Do not present the last location as current. Request a fresh ping with owner consent.",
        priority: "high",
        timeframe: "immediately",
        requires_confirmation: true,
      },
      {
        key: "request_missing_details",
        title: "Request missing case details",
        detail: "Ask the owner for: NID copy, Purchase invoice, Police station name.",
        priority: "high",
        timeframe: "within 15 minutes",
        requires_confirmation: true,
      },
      {
        key: "verify_draft",
        title: "Review the draft case file",
        detail:
          "Verify the draft-only case file before any official filing; it is not a police report.",
        priority: "medium",
        timeframe: "within 30 minutes",
        requires_confirmation: true,
      },
    ],
    evidence: [
      { label: "Guard signal", value: "guard_trigger / critical / 2m ago" },
      { label: "Device state", value: "armed=true, lockdown=true, SIM=changed" },
      { label: "Location freshness", value: "sharing=true, age=14m" },
      { label: "Case file", value: "on_device_draft, age=10m, missing=3" },
    ],
    data_freshness: {
      events_age_seconds: 120,
      device_seen_age_seconds: 45,
      location_age_seconds: 840,
      case_file_age_seconds: 600,
    },
    sources: DEMO_CITATIONS,
    grounded: true,
    used_fallback: false,
    summary_cached: false,
    provider_used: DEMO_FIXTURE_PROVIDER,
    model_used: "saved-sentinel-brief-v1",
    generated_at: new Date().toISOString(),
    disclaimer:
      "Saved demo brief shown because the backend was unreachable. Operations brief only; no external action was taken.",
  };
}

export function buildDemoIncidentDossier(incidentId: string): IncidentAgentResponse {
  const draft = [
    "[DRAFT ONLY — NOT AN OFFICIALLY SUBMITTED GENERAL DIARY]",
    "",
    "Subject: Draft Case File — Snatching",
    `Incident ID: ${incidentId}`,
    `Date & Time: ${new Date().toISOString().slice(0, 16).replace("T", " ")} UTC`,
    "Location: Mirpur 10 Roundabout, Dhaka",
    "Device: Xiaomi Redmi Note 14 Pro+ 5G (IMEI: ***********3809)",
    "",
    "Incident Narrative:",
    "My Xiaomi Redmi Note 14 Pro+ was snatched near Mirpur 10 Roundabout while I was waiting for a rickshaw. The SIM was removed and the device went offline shortly afterwards.",
    "",
    "Protection Actions Already Taken:",
    "- None recorded yet",
    "",
    "Missing Details to Verify Before Filing Online GD (https://gd.police.gov.bd/):",
    "- NID copy",
    "- Purchase invoice",
    "- Police station name",
  ].join("\n");

  return {
    incident_id: incidentId,
    language: "en",
    summary:
      "Phone snatched near Mirpur 10 - snatching (submitted for review). GD readiness is 85/100 (high). Missing information: NID copy, Purchase invoice, Police station name. Next safe actions: call 999 or go to the nearest Thana (immediately); block the lost SIM (within 15 minutes); freeze bKash / Nagad / Rocket (within 15 minutes). Verified source: National Emergency Service 999 Official Guidance. No external action was taken automatically; confirmation is required first.",
    timeline: [
      {
        timestamp: minutesAgo(18),
        event_type: "incident_created",
        note: "Incident created from the emergency flow.",
        actor_role: "user",
      },
      {
        timestamp: minutesAgo(10),
        event_type: "case_file_generated",
        note: "On-device draft GD synchronized.",
        actor_role: "device",
      },
      {
        timestamp: minutesAgo(8),
        event_type: "sim_change_detected",
        note: "SIM state changed while Guard was armed.",
        actor_role: "device",
      },
      {
        timestamp: minutesAgo(2),
        event_type: "guard_trigger",
        note: "Guard emergency trigger received from the device.",
        actor_role: "device",
      },
    ],
    readiness: {
      score: 85,
      level: "high",
      observed: [
        "Detailed incident narrative provided by user",
        "15-digit IMEI stored securely for GD & BTRC/NEIR reference",
        "Device brand and model recorded",
        "Last known location or area recorded",
        "4 timeline event(s) logged",
      ],
      missing: ["Immediate SIM blocking and MFS (bKash/Nagad/Rocket) protection steps"],
      rule_trace: [
        { rule: "narrative_length >= 20", passed: true, weight: 20 },
        { rule: "imei_present", passed: true, weight: 25 },
        { rule: "device_info_present", passed: true, weight: 15 },
        { rule: "location_present", passed: true, weight: 15 },
        { rule: "checklist_progress >= 2", passed: false, weight: 15 },
        { rule: "timeline_logged", passed: true, weight: 10 },
      ],
    },
    missing_info: [
      "NID copy",
      "Purchase invoice",
      "Police station name",
      "Immediate SIM blocking and MFS (bKash/Nagad/Rocket) protection steps",
    ],
    next_actions: [
      {
        key: "emergency_999",
        title: "Call 999 or go to the nearest Thana",
        detail:
          "Your safety comes first. Report the snatching immediately and note the time, place, and any suspect description.",
        priority: "critical",
        timeframe: "Immediately",
        completed: false,
        requires_confirmation: true,
      },
      {
        key: "sim",
        title: "Block the lost SIM",
        detail:
          "Call your operator customer care (121 from the same network; GP from another number: 01711594594) with your NID to suspend the SIM.",
        priority: "critical",
        timeframe: "Within 15 minutes",
        completed: false,
        requires_confirmation: true,
      },
      {
        key: "mfs",
        title: "Freeze bKash / Nagad / Rocket",
        detail:
          "Call bKash 16247, Nagad 16167, or Rocket 16216 and ask to temporarily lock the wallet. Never share PIN or OTP.",
        priority: "critical",
        timeframe: "Within 15 minutes",
        completed: false,
        requires_confirmation: true,
      },
      {
        key: "lock_device",
        title: "Lock the device remotely",
        detail:
          "Use Google Find Hub (google.com/android/find) or Apple Find My to lock the phone and show a recovery message.",
        priority: "high",
        timeframe: "Within 30 minutes",
        completed: false,
        requires_confirmation: true,
      },
      {
        key: "bank",
        title: "Freeze cards and mobile banking",
        detail:
          "Call your bank hotline from another phone and disable mobile banking sessions linked to the lost SIM.",
        priority: "high",
        timeframe: "Within 1 hour",
        completed: false,
        requires_confirmation: true,
      },
      {
        key: "accounts",
        title: "Secure email and social accounts",
        detail:
          "Change your Google/Apple password and revoke sessions on email, Facebook, Instagram, WhatsApp, and Telegram.",
        priority: "medium",
        timeframe: "Today",
        completed: false,
        requires_confirmation: true,
      },
      {
        key: "missing_info",
        title: "Gather the missing GD details",
        detail:
          "Before filing, collect: NID copy, Purchase invoice, Police station name, Immediate SIM blocking and MFS protection steps. Bring NID and the original purchase invoice.",
        priority: "medium",
        timeframe: "Before filing",
        completed: false,
        requires_confirmation: true,
      },
      {
        key: "gd",
        title: "File the police GD with the prefilled draft",
        detail:
          "Open gd.police.gov.bd or visit the nearest Thana with the Guardian draft, NID, invoice, and 15-digit IMEI. Keep the GD copy for SIM replacement and BTRC/NEIR follow-up.",
        priority: "high",
        timeframe: "Today",
        completed: false,
        requires_confirmation: true,
      },
    ],
    draft,
    citations: DEMO_CITATIONS,
    tool_trace: [
      {
        tool: "incident_context",
        status: "ok",
        detail: "4 of 4 timeline event(s), 0 completed action(s)",
      },
      { tool: "guard_context", status: "ok", detail: "Demo Redmi Note 14 Pro+" },
      { tool: "retrieval", status: "grounded", detail: "4 verified citation(s)" },
      { tool: "readiness", status: "ok", detail: "85/100 (high)" },
      { tool: "action_plan", status: "ok", detail: "8 deterministic step(s)" },
      {
        tool: "draft",
        status: "ok",
        detail: "Draft-only case file generated; not submitted",
      },
      {
        tool: "output_guard",
        status: "not_needed",
        detail: "Saved demo dossier; no live provider summary",
      },
      {
        tool: "provider",
        status: "fixture",
        detail: "demo_fixture/saved-dossier-v1",
      },
    ],
    confidence: "medium",
    requires_confirmation: true,
    grounded: true,
    used_fallback: false,
    provider_used: DEMO_FIXTURE_PROVIDER,
    model_used: "saved-dossier-v1",
    guard_context: {
      device_id: "demo-guard-device",
      label: "Demo Redmi Note 14 Pro+",
      armed: true,
      lockdown_active: true,
      sim_state: "changed",
      battery_percent: 37,
      network_type: "mobile",
      last_seen_at: minutesAgo(1),
      location_sharing: true,
      location_age_seconds: 840,
      latest_events: [
        {
          event_type: "guard_trigger",
          severity: "critical",
          note: "Guard emergency trigger received from the device.",
          source: "guard",
          occurred_at: minutesAgo(2),
        },
        {
          event_type: "location_update",
          severity: "info",
          note: "Emergency location update received.",
          source: "guard",
          occurred_at: minutesAgo(3),
        },
        {
          event_type: "sim_state_changed",
          severity: "critical",
          note: "SIM state changed from ready to changed.",
          source: "guard",
          occurred_at: minutesAgo(6),
        },
      ],
    },
    disclaimer:
      "Saved demo dossier shown because the backend was unreachable. DRAFT DOSSIER ONLY - not an official police report. No action is taken automatically; confirm every step first.",
    generated_at: new Date().toISOString(),
  };
}
