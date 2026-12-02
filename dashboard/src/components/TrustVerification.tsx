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
      className={`rounded-lg border px-3 py-2 text-[10px] ${
        verifiedTone
          ? "border-[#34D399]/25 bg-[#34D399]/[0.06]"
          : "border-[#FB7185]/25 bg-[#FB7185]/[0.06]"
      } ${className}`}
    >
      <div
        className={`flex items-center gap-1.5 font-semibold uppercase tracking-[0.12em] ${
          verifiedTone ? "text-[#34D399]" : "text-[#FB7185]"
        }`}
      >
        {verifiedTone ? (
          <ShieldCheck className="h-3.5 w-3.5" />
        ) : (
          <AlertTriangle className="h-3.5 w-3.5" />
        )}
        {hasEntities
          ? verifiedTone
            ? "Phone/URL claims verified"
            : `${unsupported} unsupported phone/URL claim${unsupported === 1 ? "" : "s"}`
          : "No phone/URL claims detected"}
      </div>

      {hasEntities && (
        <p className="mt-1 text-[#94A3B8]">
          Coverage {Math.round(verification.coverage * 100)}% ·{" "}
          {verification.verified_claims.length} verified · {unsupported} unsupported claim
          {unsupported === 1 ? "" : "s"}
        </p>
      )}

      {unsupported > 0 && (
        <ul className="mt-1.5 space-y-1">
          {verification.unsupported_claims.map((claim) => (
            <li key={claim.claim} className="text-[#FDA4AF]">
              <span className="font-medium">{claim.reason}</span>
              <span className="text-[#64748B]"> — {claim.claim}</span>
            </li>
          ))}
        </ul>
      )}

      {verification.citations_used.length > 0 && (
        <div className="mt-1.5 flex flex-wrap items-center gap-x-2 gap-y-1">
          <span className="text-[#64748B]">Verified sources:</span>
          {verification.citations_used.map((citation) => (
            <a
              key={citation.doc_id}
              href={citation.source_url}
              target="_blank"
              rel="noreferrer"
              className="inline-flex items-center gap-1 text-[#34D399] hover:underline"
            >
              <ExternalLink className="h-2.5 w-2.5" />
              {citation.publisher || citation.title}
            </a>
          ))}
        </div>
      )}

      {hasEntities && (
        <p className="mt-1 text-[#64748B]">{verification.disclaimer}</p>
      )}
    </div>
  );
}
