"use client";

import React, { useEffect, useRef, useState } from "react";
import {
  Bot,
  ExternalLink,
  Loader2,
  Send,
  Sparkles,
  User,
  X,
} from "lucide-react";
import {
  apiFetch,
  verifyClaims,
  type AIChatResponse,
  type ClaimVerificationResponse,
} from "@/lib/api";
import TrustVerification from "@/components/TrustVerification";

type Message = {
  id: string;
  role: "user" | "assistant";
  text: string;
  citations?: AIChatResponse["citations"];
  provider?: string;
  fallback?: boolean;
  grounded?: boolean;
  notice?: string;
  verification?: ClaimVerificationResponse;
};

const SUGGESTIONS = [
  "What should I verify before approving a case file?",
  "Summarise the steps for SIM and MFS protection.",
  "When should a user file an online GD?",
  "What evidence is needed for a snatching incident?",
];

export default function AiCopilot({ token }: { token: string }) {
  const [open, setOpen] = useState(false);
  const [input, setInput] = useState("");
  const [busy, setBusy] = useState(false);
  const [messages, setMessages] = useState<Message[]>([
    {
      id: "welcome",
      role: "assistant",
      text: "I’m Guardian AI Copilot. I answer only from the verified knowledge base and cite sources. Ask about review policy, case-file readiness, SIM/MFS protection, or online GD steps.",
      provider: "rag_guardrail",
      grounded: true,
    },
  ]);
  const scrollRef = useRef<HTMLDivElement | null>(null);

  useEffect(() => {
    if (!open) return;
    const node = scrollRef.current;
    if (node) node.scrollTop = node.scrollHeight;
  }, [messages, open]);

  async function ask(query: string) {
    const trimmed = query.trim();
    if (!trimmed || busy) return;
    const userMessage: Message = {
      id: `u-${Date.now()}`,
      role: "user",
      text: trimmed,
    };
    setMessages((current) => [...current, userMessage]);
    setInput("");
    setBusy(true);
    try {
      const res = await apiFetch<AIChatResponse>(
        "/ai/chat",
        {
          method: "POST",
          body: JSON.stringify({ query: trimmed, language: "auto" }),
        },
        token
      );
      let verification: ClaimVerificationResponse | undefined;
      try {
        verification = await verifyClaims(res.answer, token);
      } catch {
        verification = undefined;
      }
      setMessages((current) => [
        ...current,
        {
          id: `a-${Date.now()}`,
          role: "assistant",
          text: res.answer,
          citations: res.citations,
          provider: res.provider_used,
          fallback: res.used_fallback,
          grounded: res.grounded,
          notice: res.uncertainty_notice,
          verification,
        },
      ]);
    } catch (err) {
      setMessages((current) => [
        ...current,
        {
          id: `e-${Date.now()}`,
          role: "assistant",
          text: err instanceof Error ? err.message : "AI request failed.",
          fallback: true,
        },
      ]);
    } finally {
      setBusy(false);
    }
  }

  return (
    <>
      <button
        onClick={() => setOpen((value) => !value)}
        className="fixed bottom-5 right-5 z-[900] flex items-center gap-2 rounded-full bg-[#5F7562] px-4 py-3 text-xs font-semibold text-[#FAFBF9] shadow-[0_14px_32px_-10px_rgba(78,99,81,0.45)] transition hover:brightness-110"
        aria-label="Open AI Copilot"
      >
        <Sparkles className="h-4 w-4" />
        Ask Guardian AI
      </button>

      {open && (
        <div className="fixed inset-0 z-[950] flex justify-end bg-[#1F2421]/[0.06] backdrop-blur-sm">
          <button
            className="absolute inset-0 cursor-default"
            onClick={() => setOpen(false)}
            aria-label="Close AI Copilot overlay"
          />
          <aside className="relative flex h-full w-full max-w-md flex-col border-l border-[#1F2421]/[0.09] bg-white/85 backdrop-blur-sm shadow-2xl">
            <header className="flex items-center justify-between border-b border-[#1F2421]/[0.08] px-5 py-4">
              <div className="flex items-center gap-3">
                <div className="flex h-9 w-9 items-center justify-center rounded-xl bg-[#5F7562]/12 text-[#4E6351]">
                  <Bot className="h-4 w-4" />
                </div>
                <div>
                  <p className="text-sm font-semibold text-[#1F2421]">Guardian AI Copilot</p>
                  <p className="text-[10px] text-[#78817B]">Grounded • cited • reviewer-safe</p>
                </div>
              </div>
              <button
                onClick={() => setOpen(false)}
                className="rounded-lg p-1.5 text-[#5F6862] transition hover:bg-[#1F2421]/[0.06] hover:text-[#1F2421]"
                aria-label="Close"
              >
                <X className="h-4 w-4" />
              </button>
            </header>

            <div ref={scrollRef} className="flex-1 space-y-4 overflow-y-auto px-5 py-4">
              {messages.map((message) => (
                <div
                  key={message.id}
                  className={`flex gap-2.5 ${message.role === "user" ? "justify-end" : ""}`}
                >
                  {message.role === "assistant" && (
                    <div className="mt-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-[#5F7562]/12 text-[#4E6351]">
                      <Bot className="h-3.5 w-3.5" />
                    </div>
                  )}
                  <div
                    className={`max-w-[85%] rounded-2xl px-3.5 py-2.5 text-xs leading-5 ${
                      message.role === "user"
                        ? "bg-[#5F7562] text-[#FAFBF9]"
                        : "border border-[#1F2421]/[0.08] bg-white/50 text-[#2C322E]"
                    }`}
                  >
                    <p className="whitespace-pre-line">{message.text}</p>
                    {message.role === "assistant" && (
                      <div className="mt-2 flex flex-wrap items-center gap-1.5">
                        {message.provider && (
                          <span className="rounded-full bg-white/65 px-2 py-0.5 text-[9px] text-[#5F6862]">
                            {message.provider}
                          </span>
                        )}
                        {message.fallback && (
                          <span className="rounded-full bg-[#B58A42]/10 px-2 py-0.5 text-[9px] text-[#8C6226]">
                            fallback
                          </span>
                        )}
                        {message.grounded === false && (
                          <span className="rounded-full bg-[#B55858]/10 px-2 py-0.5 text-[9px] text-[#8C2F2F]">
                            not grounded
                          </span>
                        )}
                      </div>
                    )}
                    {message.notice && (
                      <p className="mt-2 text-[10px] text-[#8C6226]">{message.notice}</p>
                    )}
                    {message.verification && (
                      <TrustVerification verification={message.verification} className="mt-2" />
                    )}
                    {message.citations && message.citations.length > 0 && (
                      <div className="mt-2 space-y-1.5 border-t border-[#1F2421]/[0.08] pt-2">
                        {message.citations.map((citation) => (
                          <a
                            key={citation.doc_id}
                            href={citation.source_url}
                            target="_blank"
                            rel="noreferrer"
                            className="flex items-start gap-1.5 text-[10px] text-[#4E6351] hover:underline"
                          >
                            <ExternalLink className="mt-0.5 h-3 w-3 shrink-0" />
                            <span>
                              {citation.title} • {citation.publisher} • verified{" "}
                              {citation.last_verified}
                            </span>
                          </a>
                        ))}
                      </div>
                    )}
                  </div>
                  {message.role === "user" && (
                    <div className="mt-0.5 flex h-7 w-7 shrink-0 items-center justify-center rounded-lg bg-[#1F2421]/[0.06] text-[#5F6862]">
                      <User className="h-3.5 w-3.5" />
                    </div>
                  )}
                </div>
              ))}
              {busy && (
                <div className="flex items-center gap-2 text-[11px] text-[#5F6862]">
                  <Loader2 className="h-3.5 w-3.5 animate-spin text-[#4E6351]" />
                  Checking verified sources...
                </div>
              )}
            </div>

            {messages.length <= 1 && (
              <div className="border-t border-[#1F2421]/[0.08] px-5 py-3">
                <p className="mb-2 text-[10px] font-semibold uppercase tracking-[0.14em] text-[#78817B]">
                  Try asking
                </p>
                <div className="flex flex-wrap gap-1.5">
                  {SUGGESTIONS.map((suggestion) => (
                    <button
                      key={suggestion}
                      onClick={() => ask(suggestion)}
                      className="rounded-full border border-[#1F2421]/[0.09] bg-white/50 px-2.5 py-1 text-left text-[10px] text-[#5F6862] transition hover:border-[#5F7562]/30 hover:text-[#4E6351]"
                    >
                      {suggestion}
                    </button>
                  ))}
                </div>
              </div>
            )}

            <form
              onSubmit={(event) => {
                event.preventDefault();
                ask(input);
              }}
              className="border-t border-[#1F2421]/[0.08] p-4"
            >
              <div className="flex items-end gap-2">
                <textarea
                  value={input}
                  onChange={(event) => setInput(event.target.value)}
                  onKeyDown={(event) => {
                    if (event.key === "Enter" && !event.shiftKey) {
                      event.preventDefault();
                      ask(input);
                    }
                  }}
                  rows={2}
                  placeholder="Ask about review policy, evidence, or protection steps..."
                  className="field max-h-28 min-h-[44px] flex-1 resize-none px-3 py-2.5 text-xs"
                />
                <button
                  type="submit"
                  disabled={busy || !input.trim()}
                  className="btn-primary h-11 w-11 shrink-0 disabled:cursor-not-allowed disabled:opacity-40"
                  aria-label="Send"
                >
                  <Send className="h-4 w-4" />
                </button>
              </div>
              <p className="mt-2 text-[9px] text-[#78817B]">
                Answers are limited to verified sources. Guardian AI never files reports or blocks
                SIMs automatically.
              </p>
            </form>
          </aside>
        </div>
      )}
    </>
  );
}
