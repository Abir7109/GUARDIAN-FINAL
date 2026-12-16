"use client";

import React, { useMemo, useState } from "react";
import {
  Activity,
  AlertTriangle,
  BrainCircuit,
  CheckCircle2,
  Clock3,
  Cpu,
  Gauge,
  RefreshCw,
  Sparkles,
  Zap,
} from "lucide-react";
import { apiFetch } from "@/lib/api";
import type { AIBriefing, AIMonitoring } from "@/lib/api";
import { classNames, compactNumber, humanize, relativeTime, severityTone } from "@/lib/admin-ui";
import { Badge, EmptyState, PageHeader, Progress, Spinner } from "@/components/admin/ui";

export default function MonitoringWorkspace({
  token,
  monitoring,
  onRefresh,
  onToast,
}: {
  token: string;
  monitoring: AIMonitoring | null;
  onRefresh: () => Promise<void>;
  onToast: (tone: "success" | "danger" | "warning" | "info", title: string, message?: string) => void;
}) {
  const [briefing, setBriefing] = useState<AIBriefing | null>(null);
  const [briefingBusy, setBriefingBusy] = useState(false);
  const [error, setError] = useState("");

  const features = useMemo(
    () => Object.entries(monitoring?.feature_breakdown ?? {}).sort((a, b) => b[1] - a[1]),
    [monitoring]
  );
  const providers = useMemo(
    () => Object.entries(monitoring?.provider_breakdown ?? {}).sort((a, b) => b[1] - a[1]),
    [monitoring]
  );

  const generateBriefing = async () => {
    if (briefingBusy) return;
    setBriefingBusy(true);
    setError("");
    try {
      const response = await apiFetch<AIBriefing>("/admin/ai/briefing", {}, token);
      setBriefing(response);
      onToast("success", "Operational briefing generated", response.used_fallback ? "Deterministic fallback used." : `${response.provider_used}/${response.model_used}.`);
      await onRefresh();
    } catch (err) {
      const message = err instanceof Error ? err.message : "Briefing failed";
      setError(message);
      onToast("danger", "Briefing failed", message);
    } finally {
      setBriefingBusy(false);
    }
  };

  if (!monitoring) {
    return (
      <div className="space-y-4 animate-fade-in">
        <PageHeader eyebrow="Administration" title="AI health" description="Provider, model, ML, and interaction telemetry." />
        <section className="panel">
          <EmptyState icon={<BrainCircuit className="h-5 w-5" />} title="AI monitoring unavailable" description="Refresh to load provider and model health." />
        </section>
      </div>
    );
  }

  const fallbackRate = monitoring.ai_stats.total_requests > 0
    ? Math.round((monitoring.ai_stats.fallback_requests / monitoring.ai_stats.total_requests) * 100)
    : 0;

  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Administration"
        title="AI health"
        description="Provider configuration, fallback rate, model readiness, and recent grounded AI interactions."
        actions={
          <button type="button" className="btn-soft" onClick={onRefresh}>
            <RefreshCw className="h-4 w-4" />
            Refresh
          </button>
        }
      />

      {error && <p className="rounded-xl border border-danger/25 bg-danger-soft px-4 py-3 text-sm text-danger-fg">{error}</p>}

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <div className="panel p-4">
          <p className="g-label">AI requests</p>
          <p className="mt-1 text-2xl font-semibold text-ink">{compactNumber(monitoring.ai_stats.total_requests)}</p>
          <p className="mt-0.5 text-xs text-muted">{compactNumber(monitoring.ai_stats.total_tokens)} tokens</p>
        </div>
        <div className="panel p-4">
          <p className="g-label">Fallback rate</p>
          <p className="mt-1 text-2xl font-semibold text-ink">{fallbackRate}%</p>
          <p className="mt-0.5 text-xs text-muted">{monitoring.ai_stats.fallback_requests} fallback requests</p>
        </div>
        <div className="panel p-4">
          <p className="g-label">Avg latency</p>
          <p className="mt-1 text-2xl font-semibold text-ink">{monitoring.ai_stats.avg_latency_ms}ms</p>
          <p className="mt-0.5 text-xs text-muted">Across recorded interactions</p>
        </div>
        <div className="panel p-4">
          <p className="g-label">ML readiness</p>
          <p className="mt-1 text-2xl font-semibold text-ink">{monitoring.ml_stats.models_loaded ? "Loaded" : "Offline"}</p>
          <p className="mt-0.5 text-xs text-muted">{monitoring.ml_stats.total_inferences} inferences</p>
        </div>
      </div>

      <div className="grid gap-4 xl:grid-cols-[minmax(0,1fr)_minmax(22rem,0.75fr)]">
        <section className="panel p-4">
          <div className="flex flex-wrap items-start justify-between gap-3">
            <div>
              <h2 className="flex items-center gap-2 text-sm font-semibold text-ink">
                <Sparkles className="h-4 w-4 text-brand" />
                Operational briefing
              </h2>
              <p className="mt-0.5 text-xs leading-5 text-muted">
                Three-bullet shift briefing generated from live dashboard metrics. It is advisory, not an action.
              </p>
            </div>
            <button type="button" className="btn-primary" onClick={generateBriefing} disabled={briefingBusy}>
              {briefingBusy ? <Spinner /> : <Zap className="h-4 w-4" />}
              {briefing ? "Regenerate" : "Generate briefing"}
            </button>
          </div>
          {briefing ? (
            <div className="mt-3 rounded-xl border border-brand/20 bg-brand-soft/45 p-4">
              <div className="flex flex-wrap items-center gap-1.5">
                <Badge>{briefing.provider_used}</Badge>
                <Badge>{briefing.model_used}</Badge>
                {briefing.used_fallback && <Badge className={severityTone("warning")}>Fallback</Badge>}
                <span className="text-xs text-muted">{relativeTime(briefing.generated_at)}</span>
              </div>
              <p className="mt-2 whitespace-pre-wrap text-sm leading-6 text-ink">{briefing.briefing}</p>
              <div className="mt-3 grid grid-cols-2 gap-2 text-xs text-muted sm:grid-cols-4">
                <span>{briefing.stats.total_incidents} incidents</span>
                <span>{briefing.stats.active_incidents} active</span>
                <span>{briefing.stats.lockdowns} lockdowns</span>
                <span>{briefing.stats.online_devices}/{briefing.stats.total_devices} online</span>
              </div>
            </div>
          ) : (
            <div className="mt-3 rounded-xl border border-dashed border-line bg-subtle px-4 py-8 text-center">
              <BrainCircuit className="mx-auto h-6 w-6 text-muted" />
              <p className="mt-2 text-sm font-medium text-ink">No briefing generated</p>
              <p className="mt-1 text-xs text-muted">Generate on demand to summarize the current operational state.</p>
            </div>
          )}
        </section>

        <section className="panel p-4">
          <h2 className="flex items-center gap-2 text-sm font-semibold text-ink">
            <Cpu className="h-4 w-4 text-brand" />
            Providers and models
          </h2>
          <div className="mt-3 space-y-2">
            {[
              [monitoring.llm_config.primary_provider, `Primary · ${monitoring.llm_config.groq_model || "model unknown"}`, true],
              [monitoring.llm_config.fallback_provider, `Fallback · ${monitoring.llm_config.gemini_model || "model unknown"}`, false],
            ].map(([provider, detail, primary]) => (
              <div key={String(provider)} className="rounded-xl border border-line bg-subtle p-3">
                <div className="flex items-center justify-between gap-2">
                  <div>
                    <p className="text-sm font-medium capitalize text-ink">{provider === "groq" ? "Groq" : provider === "gemini" ? "Gemini" : provider}</p>
                    <p className="text-xs text-muted">{detail}</p>
                  </div>
                  <Badge className={primary ? severityTone("success") : ""}>{primary ? "Primary" : "Fallback"}</Badge>
                </div>
              </div>
            ))}
            <div className="rounded-xl border border-line bg-surface p-3 text-xs text-muted">
              Groq {monitoring.llm_config.groq_configured ? "configured" : "not configured"} · Gemini{" "}
              {monitoring.llm_config.gemini_configured ? "configured" : "not configured"}
            </div>
          </div>
          <div className="mt-4">
            <p className="g-label mb-1.5">Provider requests</p>
            {providers.length === 0 && <p className="text-xs text-muted">No provider data.</p>}
            {providers.map(([provider, count]) => (
              <div key={provider} className="mb-2">
                <div className="flex justify-between text-xs text-ink">
                  <span className="capitalize">{provider}</span>
                  <span className="tabular text-muted">{count}</span>
                </div>
                <Progress value={(count / Math.max(1, providers[0]?.[1] ?? 1)) * 100} />
              </div>
            ))}
          </div>
        </section>
      </div>

      <div className="grid gap-4 xl:grid-cols-3">
        <section className="panel p-4">
          <h2 className="flex items-center gap-2 text-sm font-semibold text-ink">
            <Gauge className="h-4 w-4 text-brand" />
            Feature usage
          </h2>
          <div className="mt-3 space-y-2">
            {features.length === 0 && <p className="text-xs text-muted">No feature data.</p>}
            {features.slice(0, 8).map(([feature, count]) => (
              <div key={feature}>
                <div className="flex justify-between text-xs text-ink">
                  <span className="truncate">{humanize(feature)}</span>
                  <span className="tabular text-muted">{count}</span>
                </div>
                <Progress value={(count / Math.max(1, features[0]?.[1] ?? 1)) * 100} />
              </div>
            ))}
          </div>
        </section>

        <section className="panel p-4">
          <h2 className="flex items-center gap-2 text-sm font-semibold text-ink">
            <Activity className="h-4 w-4 text-brand" />
            ML models
          </h2>
          <div className="mt-3 space-y-2 text-xs">
            <div className="flex justify-between gap-2">
              <span className="text-muted">Model version</span>
              <span className="font-mono text-ink">{monitoring.ml_stats.model_version || "unknown"}</span>
            </div>
            <div className="flex justify-between gap-2">
              <span className="text-muted">Activity classifier</span>
              <span className="text-ink">{monitoring.ml_stats.best_activity_classifier || "—"}</span>
            </div>
            <div className="flex justify-between gap-2">
              <span className="text-muted">Anomaly detector</span>
              <span className="text-ink">{monitoring.ml_stats.best_anomaly_detector || "—"}</span>
            </div>
            <div className="flex justify-between gap-2">
              <span className="text-muted">Total inferences</span>
              <span className="tabular text-ink">{monitoring.ml_stats.total_inferences}</span>
            </div>
            <div className={classNames("mt-2 flex items-center gap-2 rounded-lg px-3 py-2", monitoring.ml_stats.models_loaded ? "bg-success-soft text-success-fg" : "bg-warning-soft text-warning-fg")}>
              {monitoring.ml_stats.models_loaded ? <CheckCircle2 className="h-4 w-4" /> : <AlertTriangle className="h-4 w-4" />}
              {monitoring.ml_stats.models_loaded ? "Models loaded" : "Models not loaded"}
            </div>
          </div>
        </section>

        <section className="panel p-4">
          <h2 className="flex items-center gap-2 text-sm font-semibold text-ink">
            <Clock3 className="h-4 w-4 text-brand" />
            Health notes
          </h2>
          <ul className="mt-3 space-y-2 text-xs leading-5 text-muted">
            <li>Fallback rate above 30% means primary provider failures or budget limits; check backend logs.</li>
            <li>Briefings and dossiers must display evidence limits. Missing sources should never be silently filled.</li>
            <li>Provider calls consume the free-tier budget. Autopilot caps are enforced separately.</li>
          </ul>
        </section>
      </div>

      <section className="panel overflow-hidden">
        <div className="border-b border-line p-4">
          <h2 className="text-sm font-semibold text-ink">Recent AI interactions</h2>
          <p className="mt-0.5 text-xs text-muted">Provider, latency, tokens, and fallback state for each recorded request.</p>
        </div>
        {(monitoring.recent_interactions ?? []).length === 0 ? (
          <EmptyState icon={<BrainCircuit className="h-5 w-5" />} title="No interactions" description="AI requests will appear here." />
        ) : (
          <div className="divide-y divide-line">
            {(monitoring.recent_interactions ?? []).map((interaction) => (
              <div key={interaction.id} className="flex flex-wrap items-center gap-3 px-4 py-2.5">
                <span className="min-w-0 flex-1">
                  <span className="block truncate text-sm font-medium text-ink">{humanize(interaction.feature)}</span>
                  <span className="block truncate text-xs text-muted">
                    {interaction.provider}/{interaction.model_name} · {interaction.prompt_tokens + interaction.completion_tokens} tokens · {relativeTime(interaction.created_at)}
                  </span>
                </span>
                <Badge className={interaction.status === "success" ? severityTone("success") : severityTone("warning")}>{humanize(interaction.status)}</Badge>
                {interaction.used_fallback && <Badge className={severityTone("warning")}>Fallback</Badge>}
                <span className="text-xs tabular text-muted">{interaction.latency_ms}ms</span>
              </div>
            ))}
          </div>
        )}
      </section>
    </div>
  );
}
