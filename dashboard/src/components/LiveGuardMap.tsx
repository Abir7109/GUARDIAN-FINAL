"use client";

import { useCallback, useEffect, useRef } from "react";
import type * as Leaflet from "leaflet";
import { FileText } from "lucide-react";
import { LiveMapDevice, LiveMapEmergency } from "@/lib/api";
import "leaflet/dist/leaflet.css";

interface LiveGuardMapProps {
  devices: LiveMapDevice[];
  emergencies: LiveMapEmergency[];
  onOpenCaseFile: (incidentId: string) => void;
}

function hasLocation(device: LiveMapDevice): boolean {
  return device.latitude != null && device.longitude != null;
}

function locationAgeLabel(seconds?: number): string {
  if (seconds == null) return "unknown";
  if (seconds < 60) return `${Math.max(0, Math.floor(seconds))}s ago`;
  if (seconds < 3600) return `${Math.floor(seconds / 60)}m ago`;
  if (seconds < 86400) return `${Math.floor(seconds / 3600)}h ago`;
  return `${Math.floor(seconds / 86400)}d ago`;
}

function buildPopup(className: string) {
  const popup = document.createElement("div");
  popup.className = `${className} space-y-1 text-ink`;
  popup.style.minWidth = "200px";
  return popup;
}

function addPopupButton(popup: HTMLDivElement, label: string, onClick: () => void) {
  const link = document.createElement("button");
  link.type = "button";
  link.textContent = label;
  link.className =
    "mt-2 inline-flex items-center rounded-lg border border-brand/25 bg-brand-soft px-2.5 py-1 text-xs font-semibold text-brand-strong transition hover:bg-brand/15";
  link.addEventListener("click", onClick);
  popup.appendChild(link);
}

export default function LiveGuardMap({
  devices,
  emergencies,
  onOpenCaseFile,
}: LiveGuardMapProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const leafletRef = useRef<typeof import("leaflet") | null>(null);
  const mapRef = useRef<Leaflet.Map | null>(null);
  const markersRef = useRef<Leaflet.FeatureGroup | null>(null);
  const fittedRef = useRef<boolean>(false);
  const signatureRef = useRef<string>("");
  const dataRef = useRef({ devices, emergencies, onOpenCaseFile });
  dataRef.current = { devices, emergencies, onOpenCaseFile };

  const renderMarkers = useCallback(() => {
    const leaflet = leafletRef.current;
    const group = markersRef.current;
    const map = mapRef.current;
    if (!leaflet || !group || !map) return;

    group.clearLayers();
    const { devices: currentDevices, emergencies: currentEmergencies, onOpenCaseFile: openCaseFile } =
      dataRef.current;

    const emergenciesByDevice = new Map<string, LiveMapEmergency[]>();
    for (const emergency of currentEmergencies) {
      const list = emergenciesByDevice.get(emergency.device_id) ?? [];
      list.push(emergency);
      emergenciesByDevice.set(emergency.device_id, list);
    }

    const drawnDeviceIds = new Set<string>();
    let markerCount = 0;

    for (const device of currentDevices) {
      if (!hasLocation(device)) continue;
      drawnDeviceIds.add(device.id);
      const deviceEmergencies = emergenciesByDevice.get(device.id) ?? [];
      const isEmergency = deviceEmergencies.length > 0;
      const color = isEmergency
        ? "rgb(var(--danger))"
        : device.online
          ? device.armed
            ? "rgb(var(--brand))"
            : "rgb(var(--info))"
          : "rgb(var(--muted))";
      const size = isEmergency ? 22 : 16;
      const icon = leaflet.divIcon({
        className: "",
        html: `<span style="display:block;width:${size}px;height:${size}px;border-radius:9999px;background:${color};border:2.5px solid rgb(var(--surface));box-shadow:0 0 ${isEmergency ? 14 : 5}px ${color};"></span>`,
        iconSize: [size, size],
        iconAnchor: [size / 2, size / 2],
      });
      const marker = leaflet.marker(
        [device.latitude as number, device.longitude as number],
        { icon, title: device.label }
      );

      const popup = buildPopup("guardian-map-popup");

      const title = document.createElement("p");
      title.className = "text-sm font-semibold text-ink";
      title.textContent = device.label || "Android device";
      popup.appendChild(title);

      const owner = document.createElement("p");
      owner.className = "text-xs text-muted";
      owner.textContent = device.user_name || device.user_email || device.user_id;
      popup.appendChild(owner);

      const status = document.createElement("p");
      status.className = isEmergency
        ? "text-xs font-semibold text-danger-fg"
        : "text-xs font-medium text-ink";
      status.textContent = [
        isEmergency ? "EMERGENCY" : null,
        device.online ? "Online" : "Offline",
        device.armed ? "Armed" : null,
        device.lockdown_active ? "Lockdown active" : null,
      ]
        .filter(Boolean)
        .join(" • ");
      popup.appendChild(status);

      const location = document.createElement("p");
      location.className = "text-xs text-muted";
      location.textContent = `${device.location_source || "location"} • ${locationAgeLabel(
        device.location_age_seconds
      )}${device.accuracy_meters != null ? ` • ±${Math.round(device.accuracy_meters)}m` : ""}`;
      popup.appendChild(location);

      for (const emergency of deviceEmergencies) {
        addPopupButton(popup, "Open case file", () => openCaseFile(emergency.incident_id));
      }

      marker.bindPopup(popup);
      marker.addTo(group);
      markerCount += 1;
    }

    for (const emergency of currentEmergencies) {
      if (drawnDeviceIds.has(emergency.device_id)) continue;
      if (emergency.latitude == null || emergency.longitude == null) continue;
      const icon = leaflet.divIcon({
        className: "",
        html: '<span style="display:block;width:22px;height:22px;border-radius:9999px;background:rgb(var(--danger));border:2.5px solid rgb(var(--surface));box-shadow:0 0 14px rgb(var(--danger));"></span>',
        iconSize: [22, 22],
        iconAnchor: [11, 11],
      });
      const marker = leaflet.marker([emergency.latitude, emergency.longitude], {
        icon,
        title: emergency.title,
      });
      const popup = buildPopup("guardian-map-popup");
      const title = document.createElement("p");
      title.className = "text-sm font-semibold text-danger-fg";
      title.textContent = emergency.title;
      popup.appendChild(title);
      const detail = document.createElement("p");
      detail.className = "text-xs text-muted";
      detail.textContent = `${emergency.device_label || "Device"} • ${emergency.category}`;
      popup.appendChild(detail);
      const note = document.createElement("p");
      note.className = "text-xs leading-5 text-ink";
      note.textContent = emergency.note;
      popup.appendChild(note);
      addPopupButton(popup, "Open case file", () => openCaseFile(emergency.incident_id));
      marker.bindPopup(popup);
      marker.addTo(group);
      markerCount += 1;
    }

    if (!fittedRef.current && markerCount > 0) {
      const bounds = group.getBounds();
      if (bounds.isValid()) {
        map.fitBounds(bounds.pad(0.25), { maxZoom: 14 });
        fittedRef.current = true;
      }
    }
  }, []);

  useEffect(() => {
    let cancelled = false;
    (async () => {
      const mod = await import("leaflet");
      const leaflet = (mod.default ?? mod) as typeof import("leaflet");
      if (cancelled || !containerRef.current || mapRef.current) return;
      leafletRef.current = leaflet;
      const map = leaflet.map(containerRef.current, {
        center: [23.8103, 90.4125],
        zoom: 7,
        zoomControl: false,
        scrollWheelZoom: false,
      });
      leaflet.control.zoom({ position: "bottomright" }).addTo(map);
      leaflet
        .tileLayer("https://{s}.tile.openstreetmap.org/{z}/{x}/{y}.png", {
          maxZoom: 19,
          attribution:
            '&copy; <a href="https://www.openstreetmap.org/copyright">OpenStreetMap</a> contributors',
        })
        .addTo(map);
      markersRef.current = leaflet.featureGroup().addTo(map);
      mapRef.current = map;
      setTimeout(() => {
        if (mapRef.current) mapRef.current.invalidateSize();
      }, 0);
      renderMarkers();
    })();
    return () => {
      cancelled = true;
      mapRef.current?.remove();
      mapRef.current = null;
      markersRef.current = null;
      leafletRef.current = null;
      fittedRef.current = false;
      signatureRef.current = "";
    };
  }, [renderMarkers]);

  useEffect(() => {
    const signature = JSON.stringify([devices, emergencies]);
    if (signature === signatureRef.current) return;
    signatureRef.current = signature;
    renderMarkers();
  }, [devices, emergencies, renderMarkers]);

  const emergenciesByDevice = new Map<string, LiveMapEmergency[]>();
  for (const emergency of emergencies) {
    const list = emergenciesByDevice.get(emergency.device_id) ?? [];
    list.push(emergency);
    emergenciesByDevice.set(emergency.device_id, list);
  }

  const sortedDevices = [...devices].sort((a, b) => {
    const aEmergency = emergenciesByDevice.has(a.id) ? 0 : 1;
    const bEmergency = emergenciesByDevice.has(b.id) ? 0 : 1;
    if (aEmergency !== bEmergency) return aEmergency - bEmergency;
    if (a.online !== b.online) return a.online ? -1 : 1;
    return (a.label || "").localeCompare(b.label || "");
  });

  const hasAnyLocation =
    devices.some(hasLocation) ||
    emergencies.some((e) => e.latitude != null && e.longitude != null);

  return (
    <div className="grid gap-4 lg:grid-cols-3">
      <div className="relative z-0 h-[480px] overflow-hidden rounded-2xl border border-line bg-subtle lg:col-span-2">
        <div ref={containerRef} className="h-full w-full" />
        {!hasAnyLocation && (
          <div className="pointer-events-none absolute inset-0 z-[500] flex items-center justify-center bg-canvas/90 p-6 text-center text-sm text-muted">
            No device locations yet. Devices appear after the next armed telemetry or
            location ping sync.
          </div>
        )}
      </div>

      <div className="max-h-[480px] space-y-2 overflow-y-auto rounded-2xl border border-line bg-surface p-4 thin-scrollbar">
        <div className="mb-2 flex items-center justify-between">
          <h2 className="text-sm font-semibold text-ink">Guard devices</h2>
          <span className="text-xs text-muted">{devices.length} registered</span>
        </div>
        {sortedDevices.length === 0 ? (
          <p className="text-xs text-muted">No Guard devices registered yet.</p>
        ) : (
          sortedDevices.map((device) => {
            const deviceEmergencies = emergenciesByDevice.get(device.id) ?? [];
            const isEmergency = deviceEmergencies.length > 0;
            return (
              <div
                key={device.id}
                className={`rounded-xl border p-3 ${
                  isEmergency
                    ? "border-danger/35 bg-danger-soft/70"
                    : "border-line bg-subtle/60"
                }`}
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    <p className="truncate text-sm font-semibold text-ink">
                      {device.label || `${device.brand || ""} ${device.model || ""}`.trim() || "Android device"}
                    </p>
                    <p className="truncate text-xs text-muted">
                      {device.user_name || device.user_email || device.user_id}
                    </p>
                  </div>
                  <div className="flex flex-wrap justify-end gap-1">
                    {isEmergency && (
                      <span className="rounded-full border border-danger/25 bg-danger-soft px-2 py-0.5 text-xs font-semibold text-danger-fg">
                        Emergency
                      </span>
                    )}
                    <span
                      className={`rounded-full px-2 py-0.5 text-xs font-medium ${
                        device.online
                          ? "border border-success/25 bg-success-soft text-success-fg"
                          : "border border-line bg-subtle text-muted"
                      }`}
                    >
                      {device.online ? "Online" : "Offline"}
                    </span>
                  </div>
                </div>
                <p className="mt-1.5 text-xs leading-5 text-muted">
                  {hasLocation(device)
                    ? `${device.location_source || "location"} • ${locationAgeLabel(
                        device.location_age_seconds
                      )}${device.accuracy_meters != null ? ` • ±${Math.round(device.accuracy_meters)}m` : ""}`
                    : "No location reported"}
                  {device.armed ? " • Armed" : ""}
                  {device.lockdown_active ? " • Lockdown" : ""}
                </p>
                {isEmergency && (
                  <button
                    type="button"
                    onClick={() => onOpenCaseFile(deviceEmergencies[0].incident_id)}
                    className="mt-2 inline-flex items-center gap-1.5 rounded-lg border border-brand/25 bg-brand-soft px-2.5 py-1 text-xs font-semibold text-brand-strong transition hover:bg-brand/15"
                  >
                    <FileText className="h-3.5 w-3.5" /> Case file
                  </button>
                )}
              </div>
            );
          })
        )}
      </div>
    </div>
  );
}
