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
  return `${Math.floor(seconds / 3600)}h ago`;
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
        ? "#EF4444"
        : device.online
          ? device.armed
            ? "#5F7562"
            : "#687A7B"
          : "#8C958E";
      const size = isEmergency ? 22 : 16;
      const icon = leaflet.divIcon({
        className: "",
        html: `<span style="display:block;width:${size}px;height:${size}px;border-radius:9999px;background:${color};border:2px solid #FAFBF9;box-shadow:0 0 ${isEmergency ? 14 : 5}px ${color};"></span>`,
        iconSize: [size, size],
        iconAnchor: [size / 2, size / 2],
      });
      const marker = leaflet.marker(
        [device.latitude as number, device.longitude as number],
        { icon, title: device.label }
      );

      const popup = document.createElement("div");
      popup.style.minWidth = "190px";
      popup.style.color = "#111111";

      const title = document.createElement("p");
      title.style.fontWeight = "600";
      title.style.marginBottom = "2px";
      title.textContent = device.label || "Android device";
      popup.appendChild(title);

      const owner = document.createElement("p");
      owner.style.fontSize = "11px";
      owner.style.color = "#4B5563";
      owner.textContent = device.user_name || device.user_email || device.user_id;
      popup.appendChild(owner);

      const status = document.createElement("p");
      status.style.fontSize = "11px";
      status.style.marginTop = "4px";
      status.textContent = [
        isEmergency ? "EMERGENCY" : null,
        device.online ? "Online" : "Offline",
        device.armed ? "Armed" : null,
        device.lockdown_active ? "Lockdown" : null,
      ]
        .filter(Boolean)
        .join(" • ");
      popup.appendChild(status);

      const location = document.createElement("p");
      location.style.fontSize = "11px";
      location.style.color = "#4B5563";
      location.textContent = `${device.location_source || "location"} • ${locationAgeLabel(
        device.location_age_seconds
      )}${device.accuracy_meters != null ? ` • ±${Math.round(device.accuracy_meters)}m` : ""}`;
      popup.appendChild(location);

      for (const emergency of deviceEmergencies) {
        const link = document.createElement("button");
        link.type = "button";
        link.textContent = "Open case file";
        link.style.marginTop = "8px";
        link.style.padding = "4px 8px";
        link.style.borderRadius = "8px";
        link.style.background = "#5F7562";
        link.style.color = "#FAFBF9";
        link.style.fontSize = "11px";
        link.style.fontWeight = "600";
        link.addEventListener("click", () => openCaseFile(emergency.incident_id));
        popup.appendChild(link);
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
        html: '<span style="display:block;width:22px;height:22px;border-radius:9999px;background:#EF4444;border:2px solid #FAFBF9;box-shadow:0 0 14px #EF4444;"></span>',
        iconSize: [22, 22],
        iconAnchor: [11, 11],
      });
      const marker = leaflet.marker([emergency.latitude, emergency.longitude], {
        icon,
        title: emergency.title,
      });
      const popup = document.createElement("div");
      popup.style.minWidth = "190px";
      popup.style.color = "#111111";
      const title = document.createElement("p");
      title.style.fontWeight = "600";
      title.textContent = emergency.title;
      popup.appendChild(title);
      const detail = document.createElement("p");
      detail.style.fontSize = "11px";
      detail.style.color = "#4B5563";
      detail.textContent = `${emergency.device_label || "Device"} • ${emergency.category}`;
      popup.appendChild(detail);
      const note = document.createElement("p");
      note.style.fontSize = "11px";
      note.style.marginTop = "4px";
      note.textContent = emergency.note;
      popup.appendChild(note);
      const link = document.createElement("button");
      link.type = "button";
      link.textContent = "Open case file";
      link.style.marginTop = "8px";
      link.style.padding = "4px 8px";
      link.style.borderRadius = "8px";
      link.style.background = "#5F7562";
      link.style.color = "#FAFBF9";
      link.style.fontSize = "11px";
      link.style.fontWeight = "600";
      link.addEventListener("click", () => openCaseFile(emergency.incident_id));
      popup.appendChild(link);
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
        zoomControl: true,
      });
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
    };
  }, [renderMarkers]);

  useEffect(() => {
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
      <div className="relative z-0 h-[480px] overflow-hidden rounded-2xl border border-[#1F2421]/[0.09] lg:col-span-2">
        <div ref={containerRef} className="h-full w-full" />
        {!hasAnyLocation && (
          <div className="pointer-events-none absolute inset-0 z-[500] flex items-center justify-center bg-[#E8ECE7]/90 p-6 text-center text-sm text-[#5F6862]">
            No device locations yet. Devices appear after the next armed telemetry or
            location ping sync.
          </div>
        )}
      </div>

      <div className="max-h-[480px] space-y-2 overflow-y-auto rounded-2xl border border-[#1F2421]/[0.09] bg-[#FCFCFA] p-4">
        <div className="mb-2 flex items-center justify-between">
          <h2 className="text-sm font-semibold">Guard devices</h2>
          <span className="text-[11px] text-[#5F6862]">{devices.length} registered</span>
        </div>
        {sortedDevices.length === 0 ? (
          <p className="text-xs text-[#5F6862]">No Guard devices registered yet.</p>
        ) : (
          sortedDevices.map((device) => {
            const deviceEmergencies = emergenciesByDevice.get(device.id) ?? [];
            const isEmergency = deviceEmergencies.length > 0;
            return (
              <div
                key={device.id}
                className={`rounded-xl border p-3 ${
                  isEmergency
                    ? "border-[#B94444]/40 bg-[#FDF4F4]"
                    : "border-[#1F2421]/[0.08] bg-white/80"
                }`}
              >
                <div className="flex items-start justify-between gap-2">
                  <div>
                    <p className="text-xs font-semibold text-[#1F2421]">
                      {device.label || `${device.brand || ""} ${device.model || ""}`.trim()}
                    </p>
                    <p className="text-[11px] text-[#5F6862]">
                      {device.user_name || device.user_email || device.user_id}
                    </p>
                  </div>
                  <div className="flex flex-wrap justify-end gap-1">
                    {isEmergency && (
                      <span className="rounded-full bg-[#B94444]/12 px-2 py-0.5 text-[10px] font-semibold text-[#9E3B3B]">
                        Emergency
                      </span>
                    )}
                    <span
                      className={`rounded-full px-2 py-0.5 text-[10px] ${
                        device.online
                          ? "bg-[#5F7562]/15 text-[#4E6351]"
                          : "bg-[#1F2421]/[0.06] text-[#5F6862]"
                      }`}
                    >
                      {device.online ? "Online" : "Offline"}
                    </span>
                  </div>
                </div>
                <p className="mt-1 text-[10px] text-[#78817B]">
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
                    onClick={() => onOpenCaseFile(deviceEmergencies[0].incident_id)}
                    className="mt-2 flex items-center gap-1.5 rounded-lg border border-[#5F7562]/35 bg-[#5F7562]/12 px-2.5 py-1 text-[11px] font-medium text-[#4E6351] hover:bg-[#5F7562]/20"
                  >
                    <FileText className="h-3 w-3" /> Case file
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
