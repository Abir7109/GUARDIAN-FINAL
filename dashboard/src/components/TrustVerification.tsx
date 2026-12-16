"use client";

import { AlertTriangle, ExternalLink, ShieldCheck } from "lucide-react";
import type { ClaimVerificationResponse } from "@/lib/api";

type Props = {
  verification?: ClaimVerificationResponse | null;
  className?: string;
};

export default function TrustVerification({ verification, className = "" }: Props) {
  if (!verification) return null;

  const unsupported = verification.unsupported_claims.length;
  const hasEntities = verification.checked_entities > 0;
  const verifiedTone = unsupported === 0;

  return (
    <div
      className={`rounded-xl border px-3 py-2.5 text-xs ${
        verifiedTone
          ? "border-success/25 bg-success-soft/70 text-success-fg"
          : "border-danger/25 bg-danger-soft/70 text-danger-fg"
      } ${className}`}
    >
      <div className="flex items-center gap-1.5 font-semibold uppercase tracking-[0.08em]">
        {verifiedTone ? (
          <ShieldCheck className="h-4 w-4 shrink-0" />
        ) : (
          <AlertTriangle className="h-4 w-4 shrink-0" />
        )}
        {hasEntities
          ? verifiedTone
            ? "Phone/URL claims verified"
            : `${unsupported} unsupported phone/URL claim${unsupported === 1 ? "" : "s"}`
          : "No phone/URL claims detected"}
      </div>

      {hasEntities && (
        <p className="mt-1 leading-5 opacity-85">
          Coverage {Math.round(verification.coverage * 100)}% ·{" "}
          {verification.verified_claims.length} verified · {unsupported} unsupported claim
          {unsupported === 1 ? "" : "s"}
        </p>
      )}

      {unsupported > 0 && (
        <ul className="mt-1.5 space-y-1">
          {verification.unsupported_claims.map((claim) => (
            <li key={claim.claim} className="leading-5">
              <span className="font-medium">{claim.reason}</span>
              <span className="opacity-75"> — {claim.claim}</span>
            </li>
          ))}
        </ul>
      )}

      {verification.citations_used.length > 0 && (
        <div className="mt-1.5 flex flex-wrap items-center gap-x-2 gap-y-1">
          <span className="opacity-75">Verified sources:</span>
          {verification.citations_used.map((citation) => (
            <a
              key={citation.doc_id}
              href={citation.source_url}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1 font-medium underline-offset-2 hover:underline"
            >
              <ExternalLink className="h-3 w-3" />
              {citation.publisher || citation.title}
            </a>
          ))}
        </div>
      )}

      {hasEntities && <p className="mt-1.5 leading-5 opacity-75">{verification.disclaimer}</p>}
    </div>
  );
}
