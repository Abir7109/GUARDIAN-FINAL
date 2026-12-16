"use client";

import React, { useEffect, useRef, useState } from "react";
import { createPortal } from "react-dom";
import { AlertTriangle, CheckCircle2, Info, Loader2, X } from "lucide-react";
import { classNames } from "@/lib/admin-ui";

export function Spinner({ className = "" }: { className?: string }) {
  return <Loader2 className={classNames("h-4 w-4 animate-spin", className)} />;
}

export function PageHeader({
  eyebrow,
  title,
  description,
  actions,
}: {
  eyebrow?: string;
  title: string;
  description?: string;
  actions?: React.ReactNode;
}) {
  return (
    <div className="mb-5 flex flex-wrap items-start justify-between gap-4">
      <div className="min-w-0">
        {eyebrow && <p className="g-label mb-1">{eyebrow}</p>}
        <h1 className="text-2xl font-semibold tracking-tight text-ink">{title}</h1>
        {description && <p className="mt-1 max-w-3xl text-sm leading-6 text-muted">{description}</p>}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  );
}

export function SectionHeading({
  title,
  description,
  actions,
  className,
}: {
  title: string;
  description?: string;
  actions?: React.ReactNode;
  className?: string;
}) {
  return (
    <div className={classNames("flex flex-wrap items-start justify-between gap-3", className)}>
      <div className="min-w-0">
        <h2 className="text-sm font-semibold text-ink">{title}</h2>
        {description && <p className="mt-0.5 text-xs leading-5 text-muted">{description}</p>}
      </div>
      {actions && <div className="flex flex-wrap items-center gap-2">{actions}</div>}
    </div>
  );
}

export function Badge({
  children,
  className,
}: {
  children: React.ReactNode;
  className?: string;
}) {
  return <span className={classNames("badge", className)}>{children}</span>;
}

export function StatCard({
  label,
  value,
  hint,
  icon,
  tone = "default",
  onClick,
}: {
  label: string;
  value: React.ReactNode;
  hint?: string;
  icon?: React.ReactNode;
  tone?: "default" | "danger" | "warning" | "success";
  onClick?: () => void;
}) {
  const toneClass =
    tone === "danger"
      ? "border-danger/25 bg-danger-soft/60"
      : tone === "warning"
        ? "border-warning/25 bg-warning-soft/60"
        : tone === "success"
          ? "border-success/20 bg-success-soft/55"
          : "";
  const iconClass =
    tone === "danger"
      ? "bg-danger/10 text-danger-fg"
      : tone === "warning"
        ? "bg-warning/10 text-warning-fg"
        : tone === "success"
          ? "bg-success/10 text-success-fg"
          : "bg-brand-soft text-brand-strong";
  const content = (
    <>
      <div className="flex items-start justify-between gap-3">
        <p className="text-xs font-semibold uppercase tracking-[0.08em] text-muted">{label}</p>
        {icon && (
          <span className={classNames("grid h-8 w-8 place-items-center rounded-lg", iconClass)}>
            {icon}
          </span>
        )}
      </div>
      <p className="mt-2 text-2xl font-semibold tabular text-ink">{value}</p>
      {hint && <p className="mt-1 text-xs text-muted">{hint}</p>}
    </>
  );
  if (onClick) {
    return (
      <button
        type="button"
        onClick={onClick}
        className={classNames(
          "panel p-4 text-left transition hover:border-brand/40 hover:shadow-float",
          toneClass
        )}
      >
        {content}
      </button>
    );
  }
  return <div className={classNames("panel p-4", toneClass)}>{content}</div>;
}

export function EmptyState({
  title,
  description,
  icon,
  action,
}: {
  title: string;
  description?: string;
  icon?: React.ReactNode;
  action?: React.ReactNode;
}) {
  return (
    <div className="flex flex-col items-center justify-center px-6 py-12 text-center">
      {icon && (
        <div className="mb-3 grid h-11 w-11 place-items-center rounded-xl bg-subtle text-muted">
          {icon}
        </div>
      )}
      <p className="text-sm font-semibold text-ink">{title}</p>
      {description && <p className="mt-1 max-w-md text-sm leading-6 text-muted">{description}</p>}
      {action && <div className="mt-4">{action}</div>}
    </div>
  );
}

export function Progress({ value, tone = "brand" }: { value: number; tone?: "brand" | "danger" | "warning" }) {
  const fill = tone === "danger" ? "bg-danger" : tone === "warning" ? "bg-warning" : "bg-brand";
  return (
    <div className="h-1.5 overflow-hidden rounded-full bg-line">
      <div
        className={classNames("h-full rounded-full transition-all", fill)}
        style={{ width: `${Math.max(0, Math.min(100, value))}%` }}
      />
    </div>
  );
}

const FOCUSABLE_SELECTOR =
  "button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex='-1'])";

function useDialogFocus(open: boolean, ref: React.RefObject<HTMLElement | null>) {
  useEffect(() => {
    if (!open) return;
    const previous = document.activeElement as HTMLElement | null;
    const node = ref.current;
    const listFocusable = () =>
      Array.from(node?.querySelectorAll<HTMLElement>(FOCUSABLE_SELECTOR) ?? []).filter(
        (element) => element.offsetParent !== null || element === document.activeElement
      );
    const timer = window.setTimeout(() => {
      const preferred = node?.querySelector<HTMLElement>(
        "input:not([disabled]), textarea:not([disabled]), select:not([disabled])"
      );
      (preferred ?? listFocusable()[0])?.focus();
    }, 20);
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key !== "Tab" || !node) return;
      const focusable = listFocusable();
      if (focusable.length === 0) {
        event.preventDefault();
        return;
      }
      const first = focusable[0];
      const last = focusable[focusable.length - 1];
      const active = document.activeElement as HTMLElement | null;
      const inside = active ? node.contains(active) : false;
      if (event.shiftKey && (!inside || active === first)) {
        event.preventDefault();
        last.focus();
      } else if (!event.shiftKey && (!inside || active === last)) {
        event.preventDefault();
        first.focus();
      }
    };
    document.addEventListener("keydown", onKeyDown);
    return () => {
      window.clearTimeout(timer);
      document.removeEventListener("keydown", onKeyDown);
      previous?.focus?.();
    };
  }, [open, ref]);
}

function useEscape(open: boolean, onClose: () => void) {
  useEffect(() => {
    if (!open) return;
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === "Escape") onClose();
    };
    window.addEventListener("keydown", onKeyDown);
    return () => window.removeEventListener("keydown", onKeyDown);
  }, [open, onClose]);
}

export function Modal({
  open,
  onClose,
  title,
  description,
  children,
  footer,
  width = "max-w-lg",
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  description?: string;
  children: React.ReactNode;
  footer?: React.ReactNode;
  width?: string;
}) {
  const ref = useRef<HTMLDivElement | null>(null);
  useEscape(open, onClose);
  useDialogFocus(open, ref);
  useEffect(() => {
    if (!open) return;
    const previous = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => {
      document.body.style.overflow = previous;
    };
  }, [open]);
  if (!open || typeof document === "undefined") return null;
  return createPortal(
    <div className="fixed inset-0 z-[1200] flex items-center justify-center p-4">
      <button
        type="button"
        aria-label="Close dialog"
        className="absolute inset-0 bg-ink/35 backdrop-blur-sm"
        onClick={onClose}
      />
      <div
        ref={ref}
        role="dialog"
        aria-modal="true"
        aria-labelledby="dialog-title"
        className={classNames(
          "relative z-10 w-full overflow-hidden rounded-2xl border border-line bg-surface shadow-float",
          width
        )}
      >
        <div className="flex items-start justify-between gap-4 border-b border-line px-5 py-4">
          <div>
            <h2 id="dialog-title" className="text-base font-semibold text-ink">
              {title}
            </h2>
            {description && <p className="mt-1 text-sm leading-5 text-muted">{description}</p>}
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="btn-ghost -mr-1 -mt-1 h-8 w-8 shrink-0 rounded-lg px-0"
          >
            <X className="h-4 w-4" />
          </button>
        </div>
        <div className="max-h-[70vh] overflow-y-auto px-5 py-4 thin-scrollbar">{children}</div>
        {footer && <div className="border-t border-line bg-subtle/60 px-5 py-3">{footer}</div>}
      </div>
    </div>,
    document.body
  );
}

export function Drawer({
  open,
  onClose,
  title,
  description,
  children,
  footer,
  width = "max-w-xl",
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  description?: string;
  children: React.ReactNode;
  footer?: React.ReactNode;
  width?: string;
}) {
  const ref = useRef<HTMLDivElement | null>(null);
  useEscape(open, onClose);
  useDialogFocus(open, ref);
  useEffect(() => {
    if (!open) return;
    const previous = document.body.style.overflow;
    document.body.style.overflow = "hidden";
    return () => {
      document.body.style.overflow = previous;
    };
  }, [open]);
  if (!open || typeof document === "undefined") return null;
  return createPortal(
    <div className="fixed inset-0 z-[1100] flex justify-end">
      <button
        type="button"
        aria-label="Close drawer"
        className="absolute inset-0 bg-ink/35 backdrop-blur-sm"
        onClick={onClose}
      />
      <aside
        ref={ref}
        role="dialog"
        aria-modal="true"
        aria-labelledby="drawer-title"
        className={classNames(
          "relative z-10 flex h-full w-full flex-col border-l border-line bg-surface shadow-float animate-slide-in",
          width
        )}
      >
        <div className="flex items-start justify-between gap-4 border-b border-line px-5 py-4">
          <div>
            <h2 id="drawer-title" className="text-base font-semibold text-ink">
              {title}
            </h2>
            {description && <p className="mt-1 text-sm leading-5 text-muted">{description}</p>}
          </div>
          <button
            type="button"
            onClick={onClose}
            aria-label="Close"
            className="btn-ghost -mr-1 -mt-1 h-8 w-8 shrink-0 rounded-lg px-0"
          >
            <X className="h-4 w-4" />
          </button>
        </div>
        <div className="flex-1 overflow-y-auto px-5 py-4 thin-scrollbar">{children}</div>
        {footer && <div className="border-t border-line bg-subtle/60 px-5 py-3">{footer}</div>}
      </aside>
    </div>,
    document.body
  );
}

export function ConfirmDialog({
  open,
  onClose,
  title,
  description,
  confirmLabel = "Confirm",
  tone = "danger",
  requireText,
  requireHint,
  reasonRequired = false,
  reasonLabel = "Reason",
  initialReason = "",
  busy = false,
  error = "",
  onConfirm,
}: {
  open: boolean;
  onClose: () => void;
  title: string;
  description: React.ReactNode;
  confirmLabel?: string;
  tone?: "danger" | "brand";
  requireText?: string;
  requireHint?: string;
  reasonRequired?: boolean;
  reasonLabel?: string;
  initialReason?: string;
  busy?: boolean;
  error?: string;
  onConfirm: (value: { typed: string; reason: string }) => void;
}) {
  const [typed, setTyped] = useState("");
  const [reason, setReason] = useState(initialReason);
  const [localError, setLocalError] = useState("");

  useEffect(() => {
    if (!open) return;
    setTyped("");
    setReason(initialReason);
    setLocalError("");
  }, [open, initialReason]);

  const submit = (event: React.FormEvent) => {
    event.preventDefault();
    if (requireText && typed.trim() !== requireText) {
      setLocalError(`Type “${requireText}” exactly to continue.`);
      return;
    }
    if (reasonRequired && reason.trim().length < 3) {
      setLocalError("Enter a reason of at least 3 characters.");
      return;
    }
    setLocalError("");
    onConfirm({ typed: typed.trim(), reason: reason.trim() });
  };

  return (
    <Modal
      open={open}
      onClose={() => {
        if (!busy) onClose();
      }}
      title={title}
      description={typeof description === "string" ? description : undefined}
      footer={
        <div className="flex justify-end gap-2">
          <button type="button" className="btn-ghost" onClick={onClose} disabled={busy}>
            Cancel
          </button>
          <button
            type="submit"
            form="confirm-action-form"
            className={tone === "danger" ? "btn-danger" : "btn-primary"}
            disabled={busy}
          >
            {busy ? "Working…" : confirmLabel}
          </button>
        </div>
      }
    >
      <form id="confirm-action-form" onSubmit={submit} className="space-y-4">
        <div className="text-sm leading-6 text-muted">{description}</div>
        {reasonRequired && (
          <label className="block text-sm font-medium text-ink">
            {reasonLabel}
            <textarea
              value={reason}
              onChange={(event) => setReason(event.target.value)}
              className="field mt-1.5"
              rows={3}
              placeholder="This is stored in the audit log."
            />
          </label>
        )}
        {requireText && (
          <label className="block text-sm font-medium text-ink">
            {requireHint || `Type ${requireText} to confirm`}
            <input
              value={typed}
              onChange={(event) => setTyped(event.target.value)}
              className="field mt-1.5 font-mono"
              autoComplete="off"
              spellCheck={false}
            />
          </label>
        )}
        {(localError || error) && (
          <p className="rounded-lg border border-danger/25 bg-danger-soft px-3 py-2 text-sm text-danger-fg">
            {localError || error}
          </p>
        )}
      </form>
    </Modal>
  );
}

export type ToastMessage = {
  id: string;
  tone: "success" | "danger" | "warning" | "info";
  title: string;
  message?: string;
};

export function ToastStack({
  toasts,
  onDismiss,
}: {
  toasts: ToastMessage[];
  onDismiss: (id: string) => void;
}) {
  if (toasts.length === 0) return null;
  return (
    <div className="fixed bottom-4 right-4 z-[1300] flex w-[min(24rem,calc(100vw-2rem))] flex-col gap-2">
      {toasts.map((toast) => {
        const Icon =
          toast.tone === "success"
            ? CheckCircle2
            : toast.tone === "danger"
              ? AlertTriangle
              : toast.tone === "warning"
                ? AlertTriangle
                : Info;
        const toneClass =
          toast.tone === "success"
            ? "border-success/25 bg-success-soft text-success-fg"
            : toast.tone === "danger"
              ? "border-danger/25 bg-danger-soft text-danger-fg"
              : toast.tone === "warning"
                ? "border-warning/25 bg-warning-soft text-warning-fg"
                : "border-info/25 bg-info-soft text-info-fg";
        return (
          <div
            key={toast.id}
            role="status"
            className={classNames(
              "flex items-start gap-3 rounded-xl border px-4 py-3 shadow-float animate-fade-in",
              toneClass
            )}
          >
            <Icon className="mt-0.5 h-4 w-4 shrink-0" />
            <div className="min-w-0 flex-1">
              <p className="text-sm font-semibold">{toast.title}</p>
              {toast.message && <p className="mt-0.5 text-xs leading-5 opacity-90">{toast.message}</p>}
            </div>
            <button
              type="button"
              aria-label="Dismiss notification"
              className="opacity-60 transition hover:opacity-100"
              onClick={() => onDismiss(toast.id)}
            >
              <X className="h-3.5 w-3.5" />
            </button>
          </div>
        );
      })}
    </div>
  );
}
