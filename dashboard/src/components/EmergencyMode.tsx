"use client";

import React, { useCallback, useEffect, useRef, useState } from "react";
import {
  AlertTriangle,
  Clock3,
  MapPin,
  RefreshCw,
  ShieldAlert,
  Siren,
  Sparkles,
  X,
} from "lucide-react";
import { apiFetch } from "@/lib/api";
import type { EmergencyBriefResponse, LiveMapEmergency } from "@/lib/api";
import { buildDemoEmergencyBrief } from "@/lib/demoFixtures";

type Props = {
  emergencies: LiveMapEmergency[];
  token: string;
  onOpenLiveMap: () => void;
  onOpenIncident: (incidentId: string) => void;
};

function pretty(value?: string) {
  if (!value) return "Unknown";
  return value.replace(/_/g, " ").replace(/\b\w/g, (char) => char.toUpperCase());
}

function ageLabel(seconds?: number) {
  if (seconds == null) return "no data";
  if (seconds < 60) return `${seconds}s ago`;
  const minutes = Math.floor(seconds / 60);
  if (minutes < 60) return `${minutes}m ago`;
  return `${Math.floor(minutes / 60)}h ago`;
}

function safeSourceUrl(url?: string) {
  return url && /^https?:\/\//i.test(url) ? url : undefined;
}

function timeAgo(iso?: string) {
  if (!iso) return "just now";
  const value = new Date(iso).getTime();
  if (Number.isNaN(value)) return "just now";
  const minutes = Math.max(0, Math.floor((Date.now() - value) / 60_000));
  if (minutes < 1) return "just now";
  if (minutes < 60) return `${minutes}m ago`;
  const hours = Math.floor(minutes / 60);
  if (hours < 24) return `${hours}h ago`;
  return `${Math.floor(hours / 24)}d ago`;
}

export default function EmergencyMode({
  emergencies,
  token,
  onOpenLiveMap,
  onOpenIncident,
}: Props) {
  const [active, setActive] = useState<LiveMapEmergency | null>(null);
  const [brief, setBrief] = useState<EmergencyBriefResponse | null>(null);
  const [briefLoading, setBriefLoading] = useState(false);
  const [briefError, setBriefError] = useState("");
  const [briefFixture, setBriefFixture] = useState(false);
  const [showWhy, setShowWhy] = useState(false);
  const seen = useRef<Set<string>>(new Set());

  const loadBrief = useCallback(
    async (emergency: LiveMapEmergency) => {
      if (!token) return;
      setBriefLoading(true);
      setBriefError("");
      try {
        const res = await apiFetch<EmergencyBriefResponse>(
          `/admin/ai/emergency-brief?incident_id=${encodeURIComponent(emergency.incident_id)}`,
          {},
          token
        );
        setBrief(res);
        setBriefFixture(false);
      } catch (err) {
        setBrief(buildDemoEmergencyBrief(emergency));
        setBriefFixture(true);
        setBriefError(
          err instanceof Error
            ? `${err.message} — showing the saved demo brief.`
            : "Sentinel brief unavailable — showing the saved demo brief."
        );
      } finally {
        setBriefLoading(false);
      }
    },
    [token]
  );

  useEffect(() => {
    setBrief(null);
    setBriefError("");
    setBriefFixture(false);
    setShowWhy(false);
    if (active) {
      void loadBrief(active);
    }
  }, [active, loadBrief]);

  useEffect(() => {
    if (emergencies.length === 0) {
      setActive(null);
      return;
    }
    const unseen = emergencies.find((emergency) => !seen.current.has(emergency.incident_id));
    if (unseen) {
      seen.current.add(unseen.incident_id);
      setActive(unseen);
    }
  }, [emergencies]);

  useEffect(() => {
    if (!active) return;
    if (!emergencies.some((emergency) => emergency.incident_id === active.incident_id)) {
      setActive(null);
    }
  }, [active, emergencies]);

  if (emergencies.length === 0) return null;

  const primary = emergencies[0];
  const extra = emergencies.length - 1;

  return (
    <>
      <div className="pointer-events-none fixed inset-0 z-[60] emergency-frame" aria-hidden="true" />

      <div
        className="emergency-flash fixed inset-x-0 bottom-0 z-[70] border-t border-red-300/50 px-4 py-3 text-red-50 shadow-[0_-20px_60px_-20px_rgba(239,68,68,0.8)]"
        role="alert"
        aria-live="assertive"
      >
        <div className="mx-auto flex max-w-7xl flex-wrap items-center justify-between gap-3">
          <div className="flex min-w-0 items-center gap-3">
            <span className="relative flex h-3 w-3 shrink-0">
              <span className="absolute inline-flex h-full w-full animate-ping rounded-full bg-red-200 opacity-80" />
              <span className="relative inline-flex h-3 w-3 rounded-full bg-white" />
            </span>
            <div className="min-w-0">
              <p className="flex items-center gap-2 text-[10px] font-bold uppercase tracking-[0.2em] text-red-100">
                <Siren className="h-3.5 w-3.5" /> Emergency mode
              </p>
              <p className="truncate text-sm font-semibold">
                {primary.device_label || "Guard device"} — {primary.title}
                {extra > 0 ? ` (+${extra} more active)` : ""}
              </p>
              <p className="truncate text-[11px] text-red-100/80">
                {pretty(primary.category)} • {primary.note || "Live guard trigger"} •{" "}
                {timeAgo(primary.occurred_at)}
              </p>
            </div>
          </div>
          <div className="flex flex-wrap gap-2">
            <button
              onClick={onOpenLiveMap}
              className="rounded-lg border border-red-200/40 bg-red-950/40 px-3 py-1.5 text-xs font-semibold text-red-50 hover:bg-red-950/60"
            >
              <MapPin className="mr-1 inline h-3.5 w-3.5" /> Live map
            </button>
            <button
              onClick={() => onOpenIncident(primary.incident_id)}
              className="rounded-lg bg-red-50 px-3 py-1.5 text-xs font-bold text-red-950 hover:bg-white"
            >
              <ShieldAlert className="mr-1 inline h-3.5 w-3.5" /> Review emergency
            </button>
          </div>
        </div>
      </div>

      {active && (
        <div className="fixed inset-0 z-[90] grid place-items-center bg-black/70 p-4 backdrop-blur-sm">
          <div
            role="alertdialog"
            aria-modal="true"
            aria-label="Active emergency"
            className="emergency-frame max-h-[90vh] w-full max-w-2xl overflow-y-auto rounded-2xl border border-red-400/50 bg-[#160A0E] shadow-[0_40px_120px_-20px_rgba(239,68,68,0.55)]"
          >
            <div className="emergency-flash flex items-center justify-between gap-3 px-5 py-4 text-red-50">
              <div className="flex items-center gap-3">
                <div className="grid h-10 w-10 place-items-center rounded-xl bg-white/15">
                  <Siren className="h-5 w-5" />
                </div>
                <div>
                  <p className="text-[10px] font-bold uppercase tracking-[0.2em] text-red-100">
                    Live emergency
                  </p>
                  <p className="text-sm font-semibold">Guardian needs an admin decision</p>
                </div>
              </div>
              <button
                onClick={() => setActive(null)}
                className="rounded-lg p-1.5 text-red-100 hover:bg-white/10"
                aria-label="Acknowledge emergency popup"
              >
                <X className="h-4 w-4" />
              </button>
            </div>

            <div className="space-y-4 p-5">
              <div>
                <p className="text-lg font-bold text-[#F8FAFC]">{active.title}</p>
                <p className="mt-1 text-xs text-[#94A3B8]">
                  {active.device_label || "Unknown device"} • {pretty(active.category)} •{" "}
                  {pretty(active.status)}
                </p>
              </div>

              <div className="rounded-xl border border-cyan-400/20 bg-cyan-500/[0.05] p-3">
                <div className="flex flex-wrap items-center justify-between gap-2">
                  <p className="flex items-center gap-1.5 text-[10px] font-bold uppercase tracking-[0.14em] text-cyan-300">
                    <Sparkles className="h-3 w-3" /> Sentinel live brief
                  </p>
                  <div className="flex flex-wrap items-center gap-1.5">
                    {brief && brief.incident_id === active.incident_id && (
                      <>
                        <span className="rounded-full bg-red-500/15 px-2 py-0.5 text-[10px] font-semibold text-red-200">
                          {pretty(brief.severity)}
                        </span>
                        <span className="rounded-full bg-cyan-500/15 px-2 py-0.5 text-[10px] font-semibold text-cyan-200">
                          {pretty(brief.confidence)} confidence
                        </span>
                        {briefFixture && (
                          <span className="rounded-full bg-amber-500/15 px-2 py-0.5 text-[10px] font-semibold text-amber-200">
                            Saved demo brief
                          </span>
                        )}
                        {brief.used_fallback && (
                          <span className="rounded-full bg-amber-500/15 px-2 py-0.5 text-[10px] font-semibold text-amber-200">
                            Deterministic fallback
                          </span>
                        )}
                        {brief.summary_cached && (
                          <span className="rounded-full bg-slate-500/15 px-2 py-0.5 text-[10px] font-semibold text-slate-200">
                            Cached summary
                          </span>
                        )}
                      </>
                    )}
                    <button
                      type="button"
                      onClick={() => void loadBrief(active)}
                      disabled={briefLoading}
                      className="inline-flex items-center gap-1 rounded-lg border border-cyan-300/25 px-2 py-1 text-[10px] font-semibold text-cyan-100 hover:bg-cyan-400/10 disabled:opacity-60"
                    >
                      <RefreshCw className={`h-3 w-3 ${briefLoading ? "animate-spin" : ""}`} />
                      Refresh
                    </button>
                  </div>
                </div>

                {briefLoading && (
                  <p className="mt-2 text-xs text-[#94A3B8]">
                    Building the brief from the latest Guard state...
                  </p>
                )}

                {!briefLoading && briefError && (
                  <p className="mt-2 text-xs text-amber-200">
                    Sentinel brief unavailable: {briefError}
                  </p>
                )}

                {!briefLoading && brief && brief.incident_id === active.incident_id && (
                  <div className="mt-2 space-y-3">
                    <p className="text-xs leading-relaxed text-[#E2E8F0]">{brief.summary}</p>

                    {brief.bullets.length > 0 && (
                      <ul className="space-y-1 text-[11px] text-[#CBD5E1]">
                        {brief.bullets.slice(0, 5).map((bullet, index) => (
                          <li key={`${index}-${bullet}`} className="flex gap-1.5">
                            <span className="mt-[5px] h-1 w-1 shrink-0 rounded-full bg-cyan-300" />
                            <span>{bullet}</span>
                          </li>
                        ))}
                      </ul>
                    )}

                    {brief.recommended_actions.length > 0 && (
                      <div>
                        <p className="text-[10px] font-semibold uppercase tracking-[0.12em] text-[#64748B]">
                          Recommended next actions
                        </p>
                        <ul className="mt-1 space-y-1">
                          {brief.recommended_actions.slice(0, 4).map((action, index) => (
                            <li
                              key={`${action.key}-${index}`}
                              className="rounded-lg border border-white/[0.06] bg-white/[0.03] px-2.5 py-1.5"
                            >
                              <p className="text-[11px] font-semibold text-[#F8FAFC]">
                                {pretty(action.priority)} · {action.title}
                              </p>
                              <p className="mt-0.5 text-[10px] text-[#94A3B8]">
                                {action.detail} Target: {action.timeframe}.
                                {action.requires_confirmation
                                  ? " Requires human confirmation."
                                  : ""}
                              </p>
                            </li>
                          ))}
                        </ul>
                      </div>
                    )}

                    <div className="flex flex-wrap gap-x-3 gap-y-1 text-[10px] text-[#94A3B8]">
                      <span>Events {ageLabel(brief.data_freshness.events_age_seconds)}</span>
                      <span>Device {ageLabel(brief.data_freshness.device_seen_age_seconds)}</span>
                      <span>Location {ageLabel(brief.data_freshness.location_age_seconds)}</span>
                      <span>Case file {ageLabel(brief.data_freshness.case_file_age_seconds)}</span>
                      <span>
                        {brief.grounded
                          ? `${brief.sources.length} verified source${
                              brief.sources.length === 1 ? "" : "s"
                            }`
                          : "Context not verified"}
                      </span>
                    </div>

                    {brief.missing_information.length > 0 && (
                      <p className="text-[10px] text-amber-200/90">
                        Missing: {brief.missing_information.join(" · ")}
                      </p>
                    )}

                    <button
                      type="button"
                      onClick={() => setShowWhy((current) => !current)}
                      className="text-[10px] font-semibold text-cyan-200 underline decoration-cyan-400/40 underline-offset-2 hover:text-cyan-100"
                    >
                      {showWhy ? "Hide brief evidence" : "Why this brief?"}
                    </button>

                    {showWhy && (
                      <div className="space-y-2 rounded-lg border border-white/[0.06] bg-black/20 p-2.5">
                        {brief.evidence.length === 0 ? (
                          <p className="text-[10px] text-[#94A3B8]">
                            No deterministic evidence yet.
                          </p>
                        ) : (
                          <dl className="grid gap-1 text-[10px] sm:grid-cols-2">
                            {brief.evidence.map((item, index) => (
                              <div key={`${item.label}-${index}`}>
                                <dt className="text-[#64748B]">{item.label}</dt>
                                <dd className="text-[#E2E8F0]">{item.value}</dd>
                              </div>
                            ))}
                          </dl>
                        )}
                        {brief.sources.length > 0 && (
                          <div className="space-y-1">
                            {brief.sources.map((source, index) => {
                              const url = safeSourceUrl(source.source_url);
                              return (
                                <p
                                  key={`${source.doc_id}-${index}`}
                                  className="text-[10px] text-[#94A3B8]"
                                >
                                  {url ? (
                                    <a
                                      href={url}
                                      target="_blank"
                                      rel="noreferrer"
                                      className="font-semibold text-cyan-200 hover:underline"
                                    >
                                      {source.title}
                                    </a>
                                  ) : (
                                    <span className="font-semibold text-[#CBD5E1]">
                                      {source.title}
                                    </span>
                                  )}{" "}
                                  — {source.publisher}
                                </p>
                              );
                            })}
                          </div>
                        )}
                      </div>
                    )}

                    <p className="text-[10px] text-[#64748B]">{brief.disclaimer}</p>
                  </div>
                )}
              </div>

              <div className="grid gap-2 sm:grid-cols-2">
                <div className="rounded-xl border border-red-400/20 bg-red-500/[0.06] p-3">
                  <p className="flex items-center gap-1.5 text-[10px] uppercase tracking-[0.12em] text-red-300">
                    <AlertTriangle className="h-3 w-3" /> Trigger source
                  </p>
                  <p className="mt-1 text-xs text-[#F8FAFC]">
                    {pretty(active.source || active.severity)}
                  </p>
                </div>
                <div className="rounded-xl border border-white/[0.07] bg-white/[0.03] p-3">
                  <p className="flex items-center gap-1.5 text-[10px] uppercase tracking-[0.12em] text-[#64748B]">
                    <Clock3 className="h-3 w-3" /> Detected
                  </p>
                  <p className="mt-1 text-xs text-[#F8FAFC]">{timeAgo(active.occurred_at)}</p>
                </div>
              </div>

              <div className="rounded-xl border border-white/[0.07] bg-white/[0.03] p-3">
                <p className="flex items-center gap-1.5 text-[10px] uppercase tracking-[0.12em] text-[#64748B]">
                  <MapPin className="h-3 w-3" /> Last known location
                </p>
                <p className="mt-1 text-xs text-[#F8FAFC]">
                  {active.latitude != null && active.longitude != null
                    ? `${active.latitude.toFixed(5)}, ${active.longitude.toFixed(5)}`
                    : "Location not available yet"}
                </p>
                <p className="mt-1 text-[11px] text-[#94A3B8]">
                  {active.note || "Guard trigger received from the device."}
                </p>
              </div>

              <div className="rounded-xl border border-amber-400/20 bg-amber-500/[0.06] p-3 text-[11px] text-amber-200/90">
                GD case file: {pretty(active.case_file_status)}. Review the incident, verify the
                device, and contact the owner before filing or sharing location.
              </div>

              <div className="flex flex-wrap justify-end gap-2">
                <button
                  onClick={() => {
                    setActive(null);
                    onOpenLiveMap();
                  }}
                  className="rounded-xl border border-white/[0.1] px-4 py-2 text-xs font-medium text-[#CBD5E1] hover:border-red-300/40 hover:text-white"
                >
                  Open live map
                </button>
                <button
                  onClick={() => {
                    setActive(null);
                    onOpenIncident(active.incident_id);
                  }}
                  className="rounded-xl bg-red-500 px-4 py-2 text-xs font-bold text-white hover:bg-red-400"
                >
                  Review incident now
                </button>
              </div>
            </div>
          </div>
        </div>
      )}
    </>
  );
}
