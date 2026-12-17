"use client";

import { useCallback, useEffect, useRef, useState } from "react";
import type * as Leaflet from "leaflet";
import { FileText, LocateFixed, MapPinOff } from "lucide-react";
import { LiveMapDevice, LiveMapEmergency } from "@/lib/api";
import "leaflet/dist/leaflet.css";

export type MapFocusRequest = {
  deviceId: string;
  nonce: number;
};

interface LiveGuardMapProps {
  devices: LiveMapDevice[];
  emergencies: LiveMapEmergency[];
  onOpenCaseFile: (incidentId: string) => void;
  focusRequest?: MapFocusRequest | null;
  onFocusDevice?: (deviceId: string) => void;
  compact?: boolean;
}

const DEFAULT_CENTER: [number, number] = [23.8103, 90.4125];
const DEFAULT_ZOOM = 7;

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

function metersBetween(lat1: number, lng1: number, lat2: number, lng2: number): number {
  const dLat = (lat2 - lat1) * 111_320;
  const dLng =
    (lng2 - lng1) * 111_320 * Math.cos(((lat1 + lat2) / 2) * (Math.PI / 180));
  return Math.hypot(dLat, dLng);
}

function deviceDisplayName(device: LiveMapDevice): string {
  return (
    device.label ||
    `${device.brand || ""} ${device.model || ""}`.trim() ||
    "Android device"
  );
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
  focusRequest = null,
  onFocusDevice,
  compact = false,
}: LiveGuardMapProps) {
  const containerRef = useRef<HTMLDivElement | null>(null);
  const leafletRef = useRef<typeof import("leaflet") | null>(null);
  const mapRef = useRef<Leaflet.Map | null>(null);
  const markersRef = useRef<Leaflet.FeatureGroup | null>(null);
  const markersByDeviceRef = useRef<Map<string, Leaflet.Marker>>(new Map());
  const fittedSignatureRef = useRef<string>("");
  const signatureRef = useRef<string>("");
  const pendingFocusRef = useRef<string | null>(null);
  const focusKeyRef = useRef<string>("");
  const dataRef = useRef({ devices, emergencies, onOpenCaseFile });
  dataRef.current = { devices, emergencies, onOpenCaseFile };
  const [focusNotice, setFocusNotice] = useState("");

  const applyMarkerFocus = useCallback((marker: Leaflet.Marker, immediate: boolean) => {
    const map = mapRef.current;
    if (!map) return;
    const target = marker.getLatLng();
    const zoom = Math.max(map.getZoom(), 16);
    if (immediate) {
      map.setView(target, zoom, { animate: false });
    } else {
      map.flyTo(target, zoom, { duration: 0.6 });
    }
    marker.openPopup();
  }, []);

  const fitAll = useCallback((animate = true) => {
    const map = mapRef.current;
    const group = markersRef.current;
    if (!map || !group) return;
    const bounds = group.getBounds();
    if (bounds.isValid()) {
      map.fitBounds(bounds.pad(0.25), {
        maxZoom: group.getLayers().length > 1 ? 18 : 16,
        animate,
      });
    } else {
      map.setView(DEFAULT_CENTER, DEFAULT_ZOOM, { animate });
    }
  }, []);

  const focusDevice = useCallback(
    (deviceId: string) => {
      const marker = markersByDeviceRef.current.get(deviceId);
      if (mapRef.current && marker) {
        pendingFocusRef.current = null;
        setFocusNotice("");
        applyMarkerFocus(marker, false);
        return;
      }
      pendingFocusRef.current = deviceId;
      const device = dataRef.current.devices.find((item) => item.id === deviceId);
      const emergencyHasLocation = dataRef.current.emergencies.some(
        (item) => item.device_id === deviceId && item.latitude != null && item.longitude != null
      );
      if (device && !hasLocation(device) && !emergencyHasLocation) {
        setFocusNotice(`${device.label || "This device"} has not reported a location yet.`);
      } else if (!device && !emergencyHasLocation) {
        setFocusNotice("No location has been reported for this device yet.");
      } else {
        setFocusNotice("");
      }
    },
    [applyMarkerFocus]
  );

  const renderMarkers = useCallback(() => {
    const leaflet = leafletRef.current;
    const group = markersRef.current;
    const map = mapRef.current;
    if (!leaflet || !group || !map) return;

    let openPopupDeviceId: string | null = null;
    for (const [deviceId, marker] of markersByDeviceRef.current) {
      if (marker.isPopupOpen()) {
        openPopupDeviceId = deviceId;
        break;
      }
    }

    group.clearLayers();
    markersByDeviceRef.current = new Map();
    const { devices: currentDevices, emergencies: currentEmergencies, onOpenCaseFile: openCaseFile } =
      dataRef.current;

    const emergenciesByDevice = new Map<string, LiveMapEmergency[]>();
    for (const emergency of currentEmergencies) {
      const list = emergenciesByDevice.get(emergency.device_id) ?? [];
      list.push(emergency);
      emergenciesByDevice.set(emergency.device_id, list);
    }

    const nearbyGroups: Array<{ lat: number; lng: number; devices: LiveMapDevice[] }> = [];
    const stackByDeviceId = new Map<string, { index: number; count: number }>();
    for (const device of currentDevices) {
      if (!hasLocation(device)) continue;
      const lat = device.latitude as number;
      const lng = device.longitude as number;
      let nearby = nearbyGroups.find(
        (candidate) => metersBetween(candidate.lat, candidate.lng, lat, lng) <= 12
      );
      if (!nearby) {
        nearby = { lat, lng, devices: [] };
        nearbyGroups.push(nearby);
      }
      nearby.devices.push(device);
    }
    for (const nearby of nearbyGroups) {
      if (nearby.devices.length < 2) continue;
      nearby.devices.forEach((device, index) => {
        stackByDeviceId.set(device.id, { index, count: nearby.devices.length });
      });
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
      const stack = stackByDeviceId.get(device.id);
      const offsetX = stack ? (stack.index - (stack.count - 1) / 2) * 26 : 0;
      const icon = leaflet.divIcon({
        className: "",
        html: `<span style="display:block;width:${size}px;height:${size}px;border-radius:9999px;background:${color};border:2.5px solid rgb(var(--surface));box-shadow:0 0 ${isEmergency ? 14 : 5}px ${color};"></span>`,
        iconSize: [size, size],
        iconAnchor: [size / 2 - offsetX, size / 2],
        popupAnchor: [offsetX, 0],
      });
      const marker = leaflet.marker(
        [device.latitude as number, device.longitude as number],
        { icon, title: device.label, riseOnHover: true }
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
      markersByDeviceRef.current.set(device.id, marker);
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
        riseOnHover: true,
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
      if (!markersByDeviceRef.current.has(emergency.device_id)) {
        markersByDeviceRef.current.set(emergency.device_id, marker);
      }
      markerCount += 1;
    }

    const locatedDeviceSignature = currentDevices
      .filter(hasLocation)
      .map((device) => device.id)
      .sort()
      .join("|");
    const locatedEmergencySignature = currentEmergencies
      .filter((emergency) => emergency.latitude != null && emergency.longitude != null)
      .map((emergency) => emergency.device_id)
      .sort()
      .join("|");
    const locatedSignature = `${locatedDeviceSignature}::${locatedEmergencySignature}`;

    let focused = false;
    const pendingDeviceId = pendingFocusRef.current;
    if (pendingDeviceId) {
      const marker = markersByDeviceRef.current.get(pendingDeviceId);
      if (marker) {
        pendingFocusRef.current = null;
        focused = true;
        const immediate = fittedSignatureRef.current === "";
        fittedSignatureRef.current = locatedSignature;
        setFocusNotice("");
        applyMarkerFocus(marker, immediate);
      }
    }

    if (!focused && locatedSignature !== fittedSignatureRef.current) {
      const hadFit = fittedSignatureRef.current !== "";
      fittedSignatureRef.current = locatedSignature;
      if (markerCount > 0) {
        const bounds = group.getBounds();
        if (bounds.isValid()) {
          map.fitBounds(bounds.pad(0.25), {
            maxZoom: markerCount > 1 ? 18 : 16,
            animate: hadFit,
          });
        }
      }
    }

    if (!focused && openPopupDeviceId) {
      markersByDeviceRef.current.get(openPopupDeviceId)?.openPopup();
    }
  }, [applyMarkerFocus]);

  useEffect(() => {
    let cancelled = false;
    let resizeObserver: ResizeObserver | null = null;
    (async () => {
      const mod = await import("leaflet");
      const leaflet = (mod.default ?? mod) as typeof import("leaflet");
      if (cancelled || !containerRef.current || mapRef.current) return;
      leafletRef.current = leaflet;
      const map = leaflet.map(containerRef.current, {
        center: DEFAULT_CENTER,
        zoom: DEFAULT_ZOOM,
        zoomControl: false,
        scrollWheelZoom: true,
        wheelDebounceTime: 30,
        wheelPxPerZoomLevel: 90,
        dragging: true,
        touchZoom: true,
        doubleClickZoom: true,
        boxZoom: true,
        keyboard: true,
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
      if (typeof ResizeObserver !== "undefined") {
        resizeObserver = new ResizeObserver(() => {
          map.invalidateSize();
        });
        resizeObserver.observe(containerRef.current);
      }
      window.setTimeout(() => {
        if (mapRef.current) mapRef.current.invalidateSize();
      }, 0);
      renderMarkers();
    })();
    return () => {
      cancelled = true;
      resizeObserver?.disconnect();
      mapRef.current?.remove();
      mapRef.current = null;
      markersRef.current = null;
      markersByDeviceRef.current = new Map();
      leafletRef.current = null;
      fittedSignatureRef.current = "";
      signatureRef.current = "";
      pendingFocusRef.current = null;
      focusKeyRef.current = "";
    };
  }, [renderMarkers]);

  useEffect(() => {
    const signature = JSON.stringify([devices, emergencies]);
    if (signature === signatureRef.current) return;
    signatureRef.current = signature;
    renderMarkers();
  }, [devices, emergencies, renderMarkers]);

  useEffect(() => {
    if (!focusRequest) return;
    const key = `${focusRequest.deviceId}:${focusRequest.nonce}`;
    if (key === focusKeyRef.current) return;
    focusKeyRef.current = key;
    focusDevice(focusRequest.deviceId);
  }, [focusRequest, focusDevice]);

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
    emergencies.some((emergency) => emergency.latitude != null && emergency.longitude != null);

  const emergencyDeviceIdsWithLocation = new Set(
    emergencies
      .filter((emergency) => emergency.latitude != null && emergency.longitude != null)
      .map((emergency) => emergency.device_id)
  );
  const unlocatedDevices = devices.filter(
    (device) => !hasLocation(device) && !emergencyDeviceIdsWithLocation.has(device.id)
  );

  const selectedDeviceId = focusRequest?.deviceId ?? "";

  const mapNode = (
    <div
      className={
        compact
          ? "relative z-0 h-[300px] overflow-hidden rounded-xl border border-line bg-subtle"
          : "relative z-0 h-[480px] overflow-hidden rounded-2xl border border-line bg-subtle lg:col-span-2"
      }
    >
      <div ref={containerRef} className="h-full w-full" />
      {hasAnyLocation && (
        <button
          type="button"
          onClick={() => fitAll(true)}
          className="btn-soft absolute left-3 top-3 z-[500] h-8 px-2 text-xs shadow-sm"
          title="Fit all devices on the map"
        >
          <LocateFixed className="h-3.5 w-3.5" />
          Fit all
        </button>
      )}
      {!compact && (
        <span className="pointer-events-none absolute right-3 top-3 z-[500] rounded-lg border border-line bg-surface/85 px-2 py-1 text-[11px] text-muted shadow-sm">
          Scroll to zoom · Drag to pan
        </span>
      )}
      {focusNotice && (
        <div
          role="status"
          className="absolute bottom-3 left-3 right-16 z-[500] rounded-lg border border-warning/30 bg-surface/95 px-3 py-2 text-xs font-medium text-warning-fg shadow-sm"
        >
          {focusNotice}
        </div>
      )}
      {!compact && hasAnyLocation && !focusNotice && unlocatedDevices.length > 0 && (
        <div
          role="status"
          className="absolute bottom-3 left-3 z-[500] flex max-w-[70%] items-start gap-2 rounded-lg border border-warning/30 bg-surface/95 px-3 py-2 text-xs text-warning-fg shadow-sm"
        >
          <MapPinOff className="mt-0.5 h-3.5 w-3.5 shrink-0" />
          <span className="min-w-0 leading-5">
            <span className="font-semibold">
              {unlocatedDevices.length === 1
                ? "1 device is not on the map"
                : `${unlocatedDevices.length} devices are not on the map`}
              :{" "}
            </span>
            {unlocatedDevices.map(deviceDisplayName).join(", ")} — no location shared yet.
          </span>
        </div>
      )}
      {!hasAnyLocation && !focusNotice && (
        <div className="pointer-events-none absolute inset-0 z-[500] flex items-center justify-center bg-canvas/90 p-6 text-center text-sm text-muted">
          No device locations yet. Devices appear after the next armed telemetry or
          location ping sync.
        </div>
      )}
    </div>
  );

  if (compact) return mapNode;

  return (
    <div className="grid gap-4 lg:grid-cols-3">
      {mapNode}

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
            const isSelected = selectedDeviceId === device.id;
            const displayName = deviceDisplayName(device);
            return (
              <div
                key={device.id}
                className={`rounded-xl border p-3 transition ${
                  isEmergency
                    ? "border-danger/35 bg-danger-soft/70"
                    : "border-line bg-subtle/60"
                } ${isSelected ? "ring-2 ring-brand/40" : ""}`}
              >
                <div className="flex items-start justify-between gap-2">
                  <div className="min-w-0">
                    {onFocusDevice ? (
                      <button
                        type="button"
                        onClick={() => onFocusDevice(device.id)}
                        className="block max-w-full truncate text-left text-sm font-semibold text-ink underline-offset-2 transition hover:text-brand-strong hover:underline"
                        title={
                          hasLocation(device)
                            ? "Show this device on the map"
                            : "Show this device on the map (no location reported yet)"
                        }
                      >
                        {displayName}
                      </button>
                    ) : (
                      <p className="truncate text-sm font-semibold text-ink">{displayName}</p>
                    )}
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
