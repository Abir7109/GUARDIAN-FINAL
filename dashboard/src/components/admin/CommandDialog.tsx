"use client";

import React, { useEffect, useMemo, useRef, useState } from "react";
import { AlertTriangle, ChevronLeft, Radio, ShieldAlert, Smartphone } from "lucide-react";
import type { AdminGuardDevice } from "@/lib/api";
import {
  COMMANDS,
  commandDefaultReason,
  commandDeliveryNotice,
  deviceName,
  eligibleCommands,
  ownerLabel,
  type CommandName,
} from "@/lib/admin-ui";
import { Modal, Spinner } from "@/components/admin/ui";

export type CommandSubmit = {
  deviceId: string;
  command: CommandName;
  reason: string;
  expiryMinutes: number;
};

export default function CommandDialog({
  open,
  onClose,
  devices,
  isAdmin,
  pollMinutes,
  initialDeviceId,
  initialCommand,
  onQueue,
}: {
  open: boolean;
  onClose: () => void;
  devices: AdminGuardDevice[];
  isAdmin: boolean;
  pollMinutes?: number | null;
  initialDeviceId?: string;
  initialCommand?: CommandName;
  onQueue: (payload: CommandSubmit) => Promise<void>;
}) {
  const [deviceId, setDeviceId] = useState(initialDeviceId || "");
  const [command, setCommand] = useState<CommandName>(initialCommand || "request_checkin");
  const [reason, setReason] = useState("");
  const [expiry, setExpiry] = useState("15");
  const [stage, setStage] = useState<"compose" | "review">("compose");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  const wasOpen = useRef(false);

  const sortedDevices = useMemo(
    () =>
      [...devices].sort(
        (a, b) =>
          Number(b.lockdown_active) - Number(a.lockdown_active) ||
          Number(b.online) - Number(a.online) ||
          deviceName(a).localeCompare(deviceName(b))
      ),
    [devices]
  );

  const selected = devices.find((device) => device.id === deviceId) ?? null;
  const allowed = eligibleCommands(isAdmin, selected);
  const activeCommand = allowed.includes(command) ? command : allowed[0] || "request_checkin";
  const meta = COMMANDS[activeCommand];

  useEffect(() => {
    if (!open) {
      wasOpen.current = false;
      return;
    }
    if (wasOpen.current) return;
    wasOpen.current = true;
    const fallbackDevice =
      initialDeviceId || sortedDevices.find((item) => item.lockdown_active)?.id || sortedDevices[0]?.id || "";
    const target = devices.find((item) => item.id === fallbackDevice) ?? sortedDevices[0] ?? null;
    const nextAllowed = eligibleCommands(isAdmin, target);
    const nextCommand =
      initialCommand && nextAllowed.includes(initialCommand) ? initialCommand : nextAllowed[0] || "request_checkin";
    setDeviceId(target?.id || "");
    setCommand(nextCommand);
    setReason(commandDefaultReason(nextCommand));
    setExpiry("15");
    setStage("compose");
    setError("");
    setBusy(false);
  }, [open, initialDeviceId, initialCommand, isAdmin, devices, sortedDevices]);

  useEffect(() => {
    if (!open || !deviceId) return;
    if (devices.some((device) => device.id === deviceId)) return;
    if (sortedDevices.length === 0) {
      setDeviceId("");
      setStage("compose");
      return;
    }
    setDeviceId(sortedDevices[0].id);
    setStage("compose");
    setError("The selected device is no longer available. Choose another device.");
  }, [open, deviceId, devices, sortedDevices]);

  useEffect(() => {
    if (allowed.includes(command)) return;
    const next = allowed[0] || "request_checkin";
    setCommand(next);
    if (!reason.trim() || Object.values(COMMANDS).some((entry) => entry.defaultReason === reason)) {
      setReason(commandDefaultReason(next));
    }
  }, [allowed, command, reason]);

  const chooseDevice = (nextId: string) => {
    setDeviceId(nextId);
    const target = devices.find((item) => item.id === nextId) ?? null;
    const nextAllowed = eligibleCommands(isAdmin, target);
    if (!nextAllowed.includes(command)) {
      const next = nextAllowed[0] || "request_checkin";
      setCommand(next);
      setReason(commandDefaultReason(next));
    }
  };

  const chooseCommand = (next: CommandName) => {
    setCommand(next);
    setReason(commandDefaultReason(next));
    setError("");
  };

  const next = () => {
    setError("");
    if (!selected) {
      setError("Select a Guard device.");
      return;
    }
    if (!allowed.includes(activeCommand)) {
      setError("Your role cannot queue this command.");
      return;
    }
    if (reason.trim().length < 3) {
      setError("Enter a reason of at least 3 characters.");
      return;
    }
    const minutes = Number(expiry);
    if (!Number.isFinite(minutes) || minutes < 1 || minutes > 1440) {
      setError("Expiry must be between 1 and 1440 minutes.");
      return;
    }
    setStage("review");
  };

  const submit = async () => {
    if (!selected || busy) return;
    setBusy(true);
    setError("");
    try {
      await onQueue({
        deviceId: selected.id,
        command: activeCommand,
        reason: reason.trim(),
        expiryMinutes: Number(expiry),
      });
      onClose();
    } catch (err) {
      setError(err instanceof Error ? err.message : "Failed to queue command");
      setBusy(false);
    }
  };

  return (
    <Modal
      open={open}
      onClose={busy ? () => undefined : onClose}
      title={stage === "compose" ? "Send Guard command" : "Confirm command"}
      description={
        stage === "compose"
          ? "Commands are audited. Lockdown changes require administrator access."
          : "Review the device, action, and audit reason before queuing."
      }
      width="max-w-2xl"
      footer={
        stage === "compose" ? (
          <div className="flex flex-wrap items-center justify-between gap-2">
            <p className="text-xs text-muted">{meta.adminOnly ? "Administrator only" : "Reviewer allowed"}</p>
            <div className="flex gap-2">
              <button type="button" className="btn-ghost" onClick={onClose} disabled={busy}>
                Cancel
              </button>
              <button type="button" className="btn-primary" onClick={next} disabled={!selected}>
                Review command
              </button>
            </div>
          </div>
        ) : (
          <div className="flex flex-wrap items-center justify-between gap-2">
            <button
              type="button"
              className="btn-ghost"
              onClick={() => setStage("compose")}
              disabled={busy}
            >
              <ChevronLeft className="h-4 w-4" />
              Back
            </button>
            <div className="flex gap-2">
              <button type="button" className="btn-ghost" onClick={onClose} disabled={busy}>
                Cancel
              </button>
              <button
                type="button"
                className={meta.destructive ? "btn-danger" : "btn-primary"}
                onClick={submit}
                disabled={busy}
              >
                {busy ? <Spinner /> : meta.destructive ? <ShieldAlert className="h-4 w-4" /> : <Radio className="h-4 w-4" />}
                {busy ? "Queuing…" : meta.confirmLabel}
              </button>
            </div>
          </div>
        )
      }
    >
      {stage === "compose" ? (
        <div className="space-y-4">
          {error && (
            <p className="rounded-lg border border-danger/25 bg-danger-soft px-3 py-2 text-sm text-danger-fg">
              {error}
            </p>
          )}

          <div>
            <label className="text-sm font-medium text-ink" htmlFor="command-device">
              Guard device
            </label>
            <select
              id="command-device"
              className="field mt-1.5"
              value={deviceId}
              onChange={(event) => chooseDevice(event.target.value)}
            >
              {sortedDevices.length === 0 && <option value="">No Guard devices registered</option>}
              {sortedDevices.map((device) => (
                <option key={device.id} value={device.id}>
                  {deviceName(device)} — {ownerLabel(device)}
                  {device.lockdown_active ? " — LOCKDOWN" : device.online ? " — online" : " — offline"}
                </option>
              ))}
            </select>
            {selected && (
              <div className="mt-2 flex flex-wrap items-center gap-2 text-xs text-muted">
                <Smartphone className="h-3.5 w-3.5" />
                <span>{deviceName(selected)}</span>
                <span>•</span>
                <span>{ownerLabel(selected)}</span>
                <span>•</span>
                <span className={selected.lockdown_active ? "font-semibold text-danger-fg" : ""}>
                  {selected.lockdown_active ? "Lockdown active" : selected.online ? "Online" : "Offline"}
                </span>
              </div>
            )}
          </div>

          <fieldset>
            <legend className="text-sm font-medium text-ink">Action</legend>
            <div className="mt-2 grid gap-2 sm:grid-cols-2">
              {allowed.map((name) => {
                const entry = COMMANDS[name];
                const active = activeCommand === name;
                return (
                  <button
                    key={name}
                    type="button"
                    onClick={() => chooseCommand(name)}
                    className={
                      active
                        ? entry.destructive
                          ? "rounded-xl border border-danger/35 bg-danger-soft p-3 text-left ring-2 ring-danger/20"
                          : "rounded-xl border border-brand/35 bg-brand-soft p-3 text-left ring-2 ring-brand/15"
                        : "rounded-xl border border-line bg-surface p-3 text-left transition hover:border-brand/30 hover:bg-subtle"
                    }
                  >
                    <p className={entry.destructive ? "text-sm font-semibold text-danger-fg" : "text-sm font-semibold text-ink"}>
                      {entry.label}
                    </p>
                    <p className="mt-1 text-xs leading-5 text-muted">{entry.description}</p>
                  </button>
                );
              })}
            </div>
          </fieldset>

          <div className="grid gap-3 sm:grid-cols-[1fr_10rem]">
            <label className="block text-sm font-medium text-ink">
              Reason for audit log
              <textarea
                className="field mt-1.5"
                rows={3}
                value={reason}
                onChange={(event) => setReason(event.target.value)}
                placeholder="Describe why this action is needed."
              />
            </label>
            <label className="block text-sm font-medium text-ink">
              Expires in
              <div className="mt-1.5 flex items-center gap-2">
                <input
                  type="number"
                  min={1}
                  max={1440}
                  className="field font-mono"
                  value={expiry}
                  onChange={(event) => setExpiry(event.target.value)}
                />
                <span className="text-xs text-muted">min</span>
              </div>
              <span className="mt-1 block text-xs font-normal text-muted">1–1440 minutes</span>
            </label>
          </div>

          <p className="rounded-lg border border-line bg-subtle px-3 py-2 text-xs leading-5 text-muted">
            {commandDeliveryNotice(pollMinutes)}
          </p>
        </div>
      ) : (
        <div className="space-y-4">
          {error && (
            <p className="rounded-lg border border-danger/25 bg-danger-soft px-3 py-2 text-sm text-danger-fg">
              {error}
            </p>
          )}
          {meta.destructive && (
            <div className="flex items-start gap-3 rounded-xl border border-danger/30 bg-danger-soft p-3 text-danger-fg">
              <AlertTriangle className="mt-0.5 h-4 w-4 shrink-0" />
              <div>
                <p className="text-sm font-semibold">This changes the device state</p>
                <p className="mt-1 text-xs leading-5">
                  Lockdown takes effect after the device receives the command. The device may remain locked until an
                  unlock command or the on-device PIN is used.
                </p>
              </div>
            </div>
          )}
          <dl className="grid gap-3 rounded-xl border border-line bg-subtle p-4 sm:grid-cols-2">
            <div>
              <dt className="g-label">Device</dt>
              <dd className="mt-1 text-sm font-medium text-ink">{selected ? deviceName(selected) : "—"}</dd>
              <dd className="text-xs text-muted">{selected ? ownerLabel(selected) : ""}</dd>
            </div>
            <div>
              <dt className="g-label">Command</dt>
              <dd className={meta.destructive ? "mt-1 text-sm font-semibold text-danger-fg" : "mt-1 text-sm font-semibold text-ink"}>
                {meta.label}
              </dd>
              <dd className="text-xs text-muted">Expires in {expiry} minutes</dd>
            </div>
            <div className="sm:col-span-2">
              <dt className="g-label">Audit reason</dt>
              <dd className="mt-1 whitespace-pre-wrap text-sm leading-6 text-ink">{reason}</dd>
            </div>
            <div className="sm:col-span-2">
              <dt className="g-label">Delivery</dt>
              <dd className="mt-1 text-xs leading-5 text-muted">{commandDeliveryNotice(pollMinutes)}</dd>
            </div>
          </dl>
          <p className="text-xs leading-5 text-muted">
            The command is queued now. Acknowledgement is shown in the fleet command queue when the device reports back.
          </p>
        </div>
      )}
    </Modal>
  );
}
