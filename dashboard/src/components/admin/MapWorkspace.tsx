"use client";

import React, { useCallback, useRef } from "react";
import { FileText, MapPin, RefreshCw, ShieldAlert, Smartphone } from "lucide-react";
import type { AdminGuardDevice, LiveMapResponse } from "@/lib/api";
import { elapsedLabel, formatDateTime, humanize, relativeTime, severityTone } from "@/lib/admin-ui";
import { Badge, EmptyState, PageHeader, Spinner, StatCard } from "@/components/admin/ui";
import LiveGuardMap, { type MapFocusRequest } from "@/components/LiveGuardMap";

export default function MapWorkspace({
  liveMap,
  devices,
  loading,
  focusRequest,
  onFocusDevice,
  onRefresh,
  onOpenCaseFile,
  onOpenEmergency,
  onOpenGuard,
}: {
  liveMap: LiveMapResponse | null;
  devices: AdminGuardDevice[];
  loading: boolean;
  focusRequest: MapFocusRequest | null;
  onFocusDevice: (deviceId: string) => void;
  onRefresh: () => Promise<void>;
  onOpenCaseFile: (incidentId: string) => void;
  onOpenEmergency: () => void;
  onOpenGuard: (deviceId: string) => void;
}) {
  const mapSectionRef = useRef<HTMLElement | null>(null);
  const mapDevices = liveMap?.devices ?? [];
  const emergencies = liveMap?.emergencies ?? [];
  const located = mapDevices.filter((device) => device.latitude != null && device.longitude != null).length;
  const sharing = mapDevices.filter((device) => device.location_sharing).length;
  const online = mapDevices.filter((device) => device.online).length;
  const locatedMapDeviceIds = new Set(
    mapDevices
      .filter((device) => device.latitude != null && device.longitude != null)
      .map((device) => device.id)
  );
  const focusOnMap = useCallback(
    (deviceId: string, scroll = false) => {
      onFocusDevice(deviceId);
      if (scroll) {
        window.requestAnimationFrame(() => {
          mapSectionRef.current?.scrollIntoView({ behavior: "smooth", block: "start" });
        });
      }
    },
    [onFocusDevice]
  );
  const focusFromSideList = useCallback(
    (deviceId: string) => {
      focusOnMap(deviceId, typeof window !== "undefined" && window.innerWidth < 1024);
    },
    [focusOnMap]
  );

  return (
    <div className="space-y-4 animate-fade-in">
      <PageHeader
        eyebrow="Operate"
        title="Live map"
        description="Latest consented device locations and active emergency markers. A missing marker is not a safety signal."
        actions={
          <button type="button" className="btn-soft" onClick={onRefresh} disabled={loading}>
            {loading ? <Spinner /> : <RefreshCw className="h-4 w-4" />}
            Refresh map
          </button>
        }
      />

      <div className="grid gap-3 sm:grid-cols-2 xl:grid-cols-4">
        <StatCard label="Map devices" value={mapDevices.length} hint={`${located} with a location`} icon={<MapPin className="h-4 w-4" />} />
        <StatCard label="Online" value={online} hint={`${mapDevices.length - online} offline`} icon={<Smartphone className="h-4 w-4" />} tone={online < mapDevices.length ? "warning" : "success"} />
        <StatCard label="Sharing location" value={sharing} hint="Consent-based reporting" icon={<MapPin className="h-4 w-4" />} />
        <StatCard
          label="Emergencies"
          value={emergencies.length}
          hint={emergencies.length > 0 ? "Live map active" : "No live emergency marker"}
          icon={<ShieldAlert className="h-4 w-4" />}
          tone={emergencies.length > 0 ? "danger" : "success"}
          onClick={emergencies.length > 0 ? onOpenEmergency : undefined}
        />
      </div>

      <section ref={mapSectionRef} className="panel scroll-mt-24 p-3">
        {liveMap ? (
          <LiveGuardMap
            devices={mapDevices}
            emergencies={emergencies}
            onOpenCaseFile={onOpenCaseFile}
            focusRequest={focusRequest}
            onFocusDevice={focusFromSideList}
          />
        ) : (
          <EmptyState
            icon={<MapPin className="h-5 w-5" />}
            title="Map data unavailable"
            description="Refresh to load device and emergency locations from the backend."
          />
        )}
        <p className="px-2 pt-2 text-xs text-muted">
          {liveMap ? `Generated ${formatDateTime(liveMap.generated_at)} · polling every 12 seconds` : "No generated_at value."}
        </p>
      </section>

      <section className="panel overflow-hidden">
        <div className="flex items-center justify-between border-b border-line p-4">
          <div>
            <h2 className="text-sm font-semibold text-ink">Active emergency markers</h2>
            <p className="mt-0.5 text-xs text-muted">Only live, unexpired Guard emergencies are shown.</p>
          </div>
          {emergencies.length > 0 && (
            <button type="button" className="btn-danger-soft" onClick={onOpenEmergency}>
              Open response
            </button>
          )}
        </div>
        {emergencies.length === 0 ? (
          <EmptyState icon={<ShieldAlert className="h-5 w-5" />} title="No live emergencies" description="Active emergencies and device lockdowns still surface in the persistent ribbon." />
        ) : (
          <div className="divide-y divide-line">
            {emergencies.map((emergency) => (
              <div key={emergency.incident_id} className="flex flex-wrap items-start gap-3 px-4 py-3">
                <span className="mt-0.5 grid h-8 w-8 shrink-0 place-items-center rounded-lg bg-danger-soft text-danger-fg">
                  <ShieldAlert className="h-4 w-4" />
                </span>
                <div className="min-w-0 flex-1">
                  <div className="flex flex-wrap items-center gap-1.5">
                    <p className="text-sm font-medium text-ink">{emergency.title}</p>
                    <Badge className={severityTone("critical")}>{humanize(emergency.severity)}</Badge>
                    <Badge>{humanize(emergency.category)}</Badge>
                  </div>
                  <p className="mt-0.5 text-xs text-muted">
                    {emergency.device_label || emergency.device_id.slice(0, 10)} · active {elapsedLabel(emergency.occurred_at)} ·{" "}
                    {emergency.latitude != null && emergency.longitude != null ? `${emergency.latitude.toFixed(4)}, ${emergency.longitude.toFixed(4)}` : "no coordinates"}
                  </p>
                  <p className="mt-1 text-xs leading-5 text-ink">{emergency.note || "No operator note."}</p>
                </div>
                <div className="flex flex-wrap gap-1.5">
                  <button type="button" className="btn-ghost h-8 px-2 text-xs" onClick={() => onOpenGuard(emergency.device_id)}>
                    Fleet
                  </button>
                  <button
                    type="button"
                    className="btn-ghost h-8 px-2 text-xs"
                    onClick={() => focusOnMap(emergency.device_id, true)}
                    title="Show this emergency on the map"
                  >
                    <MapPin className="h-3.5 w-3.5" />
                    Map
                  </button>
                  <button type="button" className="btn-soft h-8 px-2 text-xs" onClick={() => onOpenCaseFile(emergency.incident_id)}>
                    <FileText className="h-3.5 w-3.5" />
                    Case file
                  </button>
                </div>
              </div>
            ))}
          </div>
        )}
      </section>

      <section className="panel p-4">
        <div className="flex flex-wrap items-center justify-between gap-2">
          <div>
            <p className="text-sm font-semibold text-ink">Location freshness</p>
            <p className="mt-0.5 text-xs text-muted">Registered Guard devices, including those without a map location.</p>
          </div>
          <Badge>{devices.length} registered</Badge>
        </div>
        <div className="mt-3 grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
          {devices.map((device) => {
            const label = device.label || device.model || device.device_fingerprint.slice(0, 8);
            const canLocate = locatedMapDeviceIds.has(device.id);
            return (
              <div key={device.id} className="rounded-lg border border-line bg-subtle px-3 py-2">
                <div className="flex items-center justify-between gap-2">
                  {canLocate ? (
                    <button
                      type="button"
                      onClick={() => focusOnMap(device.id, true)}
                      className="truncate text-left text-xs font-medium text-ink underline-offset-2 transition hover:text-brand-strong hover:underline"
                      title="Show this device on the map"
                    >
                      {label}
                    </button>
                  ) : (
                    <p className="truncate text-xs font-medium text-ink">{label}</p>
                  )}
                  <span className="text-xs text-muted">{device.online ? "online" : "offline"}</span>
                </div>
                <p className="mt-0.5 text-xs text-muted">
                  {device.location_sharing ? `sharing · ${relativeTime(device.last_location_at)}` : "location not shared"} ·{" "}
                  {device.lockdown_active ? "lockdown" : device.armed ? "armed" : "disarmed"}
                </p>
              </div>
            );
          })}
        </div>
      </section>
    </div>
  );
}
