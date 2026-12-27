from __future__ import annotations

import json
import re
import time
from abc import ABC, abstractmethod
from dataclasses import dataclass, field
from typing import Any, AsyncGenerator, Optional

import httpx

from app.core.config import Settings, get_settings

SYSTEM_SAFETY_PROMPT = """You are Guardian AI, a privacy-aware mobile theft response and digital account protection companion for users in Bangladesh.
STRICT RULES:
1. Never invent incident facts, dates, locations, IMEIs, phone numbers, URLs, or official procedures.
2. Only state official numbers or URLs present in the provided verified knowledge context.
3. Never declare that a phone is stolen based solely on AI or sensor scores, and never identify or accuse suspects.
4. Never claim Guardian AI directly files an Online GD, blocks a SIM, or contacts 999 automatically.
5. Clearly distinguish user-reported facts from AI suggestions.
6. Reply in the requested language (English or Bangla / বাংলা) using clear, calm, actionable steps.
7. Write clean conversational plain text. Never use Markdown symbols such as **, *, #, or backticks. Use short paragraphs; when listing steps, start each line with "1." or "•"."""

# Informational pay-as-you-go prices in USD per million tokens (input, output).
# Free-tier calls still cost $0; these entries only keep monitoring estimates
# honest for models whose paid pricing is known. Unknown models estimate $0.
MODEL_PRICES_PER_MILLION: dict[str, tuple[float, float]] = {
    "openai/gpt-oss-120b": (0.15, 0.60),
    "openai/gpt-oss-20b": (0.075, 0.30),
    "qwen/qwen3.8-27b": (0.80, 4.00),
    "llama-3.3-70b-versatile": (0.59, 0.79),
    "meta-llama/llama-3.3-70b-versatile": (0.59, 0.79),
    "gemini-2.5-flash": (0.30, 2.50),
    "gemini-3.5-flash-lite": (0.30, 2.50),
    "gemini-3.1-flash-lite": (0.25, 1.50),
}

# Process-wide provider cooldowns so 429s are honored even though callers build
# fresh LLMRouter instances. Keyed by provider name, value is time.monotonic().
_PROVIDER_COOLDOWN_UNTIL: dict[str, float] = {}


def estimate_cost_usd(model: str, prompt_tokens: int, completion_tokens: int) -> float:
    price = MODEL_PRICES_PER_MILLION.get(model)
    if price is None:
        return 0.0
    return round((prompt_tokens * price[0] + completion_tokens * price[1]) / 1_000_000, 6)


def provider_is_cooling_down(name: str) -> bool:
    return time.monotonic() < _PROVIDER_COOLDOWN_UNTIL.get(name, 0.0)


def mark_provider_cooldown(name: str, seconds: float = 60.0) -> None:
    _PROVIDER_COOLDOWN_UNTIL[name] = time.monotonic() + max(1.0, seconds)


def _parse_json_object(content: str) -> dict[str, Any]:
    """Parse strict or fenced JSON objects; raise ValueError when unusable."""
    cleaned = content.strip()
    if cleaned.startswith("```"):
        cleaned = re.sub(r"^```(?:json)?\s*", "", cleaned, flags=re.IGNORECASE)
        cleaned = re.sub(r"\s*```$", "", cleaned)
    try:
        parsed = json.loads(cleaned)
    except json.JSONDecodeError:
        match = re.search(r"\{.*\}", cleaned, flags=re.DOTALL)
        if match is None:
            raise ValueError("LLM response was not valid JSON") from None
        parsed = json.loads(match.group(0))
    if not isinstance(parsed, dict):
        raise ValueError("LLM JSON response was not an object")
    return parsed


def _sanitize_error(message: str) -> str:
    """Keep API keys (Gemini puts them in the URL) out of stored error strings."""
    return re.sub(r"(key=)[^&\s]+", r"\1***", message)


def _clone_with_model(provider: "LLMProvider", model: str) -> "LLMProvider":
    if provider.name == "groq":
        return GroqProvider(provider.api_key, model, provider.timeout)  # type: ignore[attr-defined]
    if provider.name == "gemini":
        return GeminiProvider(provider.api_key, model, provider.timeout)  # type: ignore[attr-defined]
    return provider


def redact_sensitive_fields(text: str) -> str:
    """Mask IMEIs, BD phone numbers, and exact lat/lng decimals before external LLM calls."""
    masked = re.sub(r"\b(\d{11})(\d{4})\b", r"***********\2", text)
    masked = re.sub(
        r"(?<!\d)(?:\+?880|0)1[3-9]\d{8}(?!\d)",
        "[PHONE REDACTED]",
        masked,
    )
    masked = re.sub(r"(-?\d{1,2}\.\d{3})\d+", r"\1***", masked)
    return masked


_MD_IMAGE_RE = re.compile(r"!\[([^\]]*)\]\(([^)\s]*)\)")
_MD_LINK_RE = re.compile(r"\[([^\]]+)\]\(([^)\s]*)\)")
_MD_INLINE_CODE_RE = re.compile(r"`([^`\n]+)`")
_MD_BOLD_STAR_RE = re.compile(r"\*\*(.+?)\*\*")
_MD_BOLD_UNDER_RE = re.compile(r"__(.+?)__")
_MD_ITALIC_STAR_RE = re.compile(r"(?<!\*)\*(?!\s)(.+?)(?<!\s)\*(?!\*)")
_MD_ITALIC_UNDER_RE = re.compile(r"(?<![A-Za-z0-9])_(?!\s)(.+?)(?<!\s)_(?![A-Za-z0-9])")
_MD_STRIKE_RE = re.compile(r"~~(.+?)~~")
_MD_HEADING_RE = re.compile(r"^\s{0,3}#{1,6}\s*")
_MD_HR_RE = re.compile(r"^\s*([-*_]\s*){3,}$")
_MD_BULLET_RE = re.compile(r"^(\s*)[-*+•]\s+(.*)$")
_MD_QUOTE_RE = re.compile(r"^\s*>\s?")
_MD_NUMBERED_RE = re.compile(r"^(\s*\d+[.)])\s+(.*)$")


def _clean_inline_markdown(text: str) -> str:
    cleaned = _MD_IMAGE_RE.sub(r"\1", text)
    cleaned = _MD_LINK_RE.sub(
        lambda m: f"{m.group(1)} ({m.group(2)})" if m.group(2) else m.group(1),
        cleaned,
    )
    cleaned = _MD_INLINE_CODE_RE.sub(r"\1", cleaned)
    cleaned = _MD_BOLD_STAR_RE.sub(r"\1", cleaned)
    cleaned = _MD_BOLD_UNDER_RE.sub(r"\1", cleaned)
    cleaned = _MD_ITALIC_STAR_RE.sub(r"\1", cleaned)
    cleaned = _MD_ITALIC_UNDER_RE.sub(r"\1", cleaned)
    cleaned = _MD_STRIKE_RE.sub(r"\1", cleaned)
    cleaned = cleaned.replace("**", "").replace("`", "")
    cleaned = re.sub(r"[ \t]*\*[ \t]*", " ", cleaned)
    cleaned = re.sub(r"[ \t]{2,}", " ", cleaned)
    return cleaned.strip()


def plain_chat_text(text: str) -> str:
    """Turn Markdown-style model output into clean conversational text."""
    if not text:
        return ""
    source = text.replace("\r\n", "\n").replace("\r", "\n")
    source = re.sub(r"```[A-Za-z0-9_+-]*\n?", "", source)
    source = re.sub(r"<br\s*/?>", "\n", source, flags=re.IGNORECASE)
    lines: list[str] = []
    for raw_line in source.split("\n"):
        line = raw_line.rstrip()
        if not line.strip():
            lines.append("")
            continue
        if _MD_HR_RE.match(line):
            continue
        line = _MD_HEADING_RE.sub("", line).strip()
        line = re.sub(r"\s+#+\s*$", "", line)
        line = _MD_QUOTE_RE.sub("", line)
        bullet = _MD_BULLET_RE.match(line)
        if bullet:
            content = _clean_inline_markdown(bullet.group(2))
            lines.append(f"{bullet.group(1)}• {content}".rstrip())
            continue
        numbered = _MD_NUMBERED_RE.match(line)
        if numbered:
            content = _clean_inline_markdown(numbered.group(2))
            lines.append(f"{numbered.group(1)} {content}".rstrip())
            continue
        lines.append(_clean_inline_markdown(line))
    result = "\n".join(lines)
    result = re.sub(r"\n{3,}", "\n\n", result)
    return result.strip()


@dataclass
class LLMResult:
    text: str
    provider: str
    model: str
    used_fallback: bool = False
    latency_ms: float = 0.0
    prompt_tokens: int = 0
    completion_tokens: int = 0
    estimated_cost_usd: float = 0.0
    parsed_json: Optional[dict[str, Any]] = None
    error: Optional[str] = None


class LLMProvider(ABC):
    name: str

    @abstractmethod
    async def generate_text(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
        temperature: float = 0.2,
        max_tokens: int = 900,
        json_mode: bool = False,
    ) -> LLMResult: ...

    @abstractmethod
    async def health_check(self) -> dict[str, Any]: ...


class GroqProvider(LLMProvider):
    name = "groq"
    ENDPOINT = "https://api.groq.com/openai/v1/chat/completions"

    def __init__(self, api_key: str, model: str, timeout: float = 20.0) -> None:
        self.api_key = api_key
        self.model = model
        self.timeout = timeout

    async def generate_text(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
        temperature: float = 0.2,
        max_tokens: int = 900,
        json_mode: bool = False,
    ) -> LLMResult:
        if not self.api_key:
            raise RuntimeError("GROQ_API_KEY is not configured")

        payload: dict[str, Any] = {
            "model": self.model,
            "messages": [
                {"role": "system", "content": system_prompt},
                {"role": "user", "content": user_prompt},
            ],
            "temperature": temperature,
            "max_tokens": max_tokens,
        }
        if json_mode:
            payload["response_format"] = {"type": "json_object"}

        headers = {
            "Authorization": f"Bearer {self.api_key}",
            "Content-Type": "application/json",
        }

        t0 = time.perf_counter()
        async with httpx.AsyncClient(timeout=self.timeout) as client:
            resp = await client.post(self.ENDPOINT, headers=headers, json=payload)
            resp.raise_for_status()
            data = resp.json()
        latency_ms = (time.perf_counter() - t0) * 1000.0

        if not isinstance(data, dict):
            raise RuntimeError("Groq returned an unexpected response body")
        choices = data.get("choices") or []
        if not choices:
            raise RuntimeError("Groq returned no choices")
        first_choice = choices[0]
        if not isinstance(first_choice, dict):
            raise RuntimeError("Groq returned a malformed choice")
        message = first_choice.get("message") or {}
        if not isinstance(message, dict):
            raise RuntimeError("Groq returned a malformed message")
        content = message.get("content")
        if not isinstance(content, str) or not content.strip():
            raise RuntimeError("Groq returned empty content")
        usage = data.get("usage") or {}
        if not isinstance(usage, dict):
            usage = {}
        pt = int(usage.get("prompt_tokens", 0) or 0)
        ct = int(usage.get("completion_tokens", 0) or 0)
        parsed = _parse_json_object(content) if json_mode else None

        return LLMResult(
            text=content,
            provider=self.name,
            model=self.model,
            latency_ms=round(latency_ms, 2),
            prompt_tokens=pt,
            completion_tokens=ct,
            estimated_cost_usd=estimate_cost_usd(self.model, pt, ct),
            parsed_json=parsed,
        )

    async def health_check(self) -> dict[str, Any]:
        return {
            "provider": self.name,
            "model": self.model,
            "configured": bool(self.api_key),
        }


class GeminiProvider(LLMProvider):
    name = "gemini"

    def __init__(self, api_key: str, model: str, timeout: float = 20.0) -> None:
        self.api_key = api_key
        self.model = model
        self.timeout = timeout

    async def generate_text(
        self,
        *,
        system_prompt: str,
        user_prompt: str,
        temperature: float = 0.2,
        max_tokens: int = 900,
        json_mode: bool = False,
    ) -> LLMResult:
        if not self.api_key:
            raise RuntimeError("GEMINI_API_KEY is not configured")

        url = (
            f"https://generativelanguage.googleapis.com/v1beta/models/"
            f"{self.model}:generateContent?key={self.api_key}"
        )
        gen_cfg: dict[str, Any] = {
            "temperature": temperature,
            "maxOutputTokens": max_tokens,
        }
        if json_mode:
            gen_cfg["responseMimeType"] = "application/json"

        payload = {
            "systemInstruction": {"parts": [{"text": system_prompt}]},
            "contents": [{"role": "user", "parts": [{"text": user_prompt}]}],
            "generationConfig": gen_cfg,
        }

        t0 = time.perf_counter()
        async with httpx.AsyncClient(timeout=self.timeout) as client:
            resp = await client.post(url, json=payload)
            resp.raise_for_status()
            data = resp.json()
        latency_ms = (time.perf_counter() - t0) * 1000.0

        if not isinstance(data, dict):
            raise RuntimeError("Gemini returned an unexpected response body")
        candidates = data.get("candidates") or []
        if not candidates:
            raise RuntimeError("Gemini returned empty candidates")
        candidate = candidates[0] if isinstance(candidates[0], dict) else {}
        content_obj = candidate.get("content") or {}
        if not isinstance(content_obj, dict):
            raise RuntimeError("Gemini returned a malformed candidate")
        parts = content_obj.get("parts") or []
        content = "".join(
            part.get("text", "") for part in parts if isinstance(part, dict)
        )
        if not content.strip():
            raise RuntimeError("Gemini returned empty content")
        usage = data.get("usageMetadata") or {}
        if not isinstance(usage, dict):
            usage = {}
        pt = int(usage.get("promptTokenCount", 0) or 0)
        ct = int(usage.get("candidatesTokenCount", 0) or 0)
        parsed = _parse_json_object(content) if json_mode else None

        return LLMResult(
            text=content,
            provider=self.name,
            model=self.model,
            latency_ms=round(latency_ms, 2),
            prompt_tokens=pt,
            completion_tokens=ct,
            estimated_cost_usd=estimate_cost_usd(self.model, pt, ct),
            parsed_json=parsed,
        )

    async def health_check(self) -> dict[str, Any]:
        return {
            "provider": self.name,
            "model": self.model,
            "configured": bool(self.api_key),
        }


class LLMRouter:
    """Provider-independent LLM router with transient retry, controlled fallback, and deterministic safe fallback."""

    def __init__(self, settings: Optional[Settings] = None) -> None:
        self.settings = settings or get_settings()
        self.providers: dict[str, LLMProvider] = {
            "groq": GroqProvider(
                api_key=self.settings.groq_api_key,
                model=self.settings.groq_model,
                timeout=self.settings.llm_timeout_seconds,
            ),
            "gemini": GeminiProvider(
                api_key=self.settings.gemini_api_key,
                model=self.settings.gemini_model,
                timeout=self.settings.llm_timeout_seconds,
            ),
        }

    def _ordered_providers(self, task_prefer: Optional[str] = None) -> list[LLMProvider]:
        keys = [
            task_prefer,
            self.settings.llm_primary_provider,
            self.settings.llm_fallback_provider,
            *self.providers.keys(),
        ]
        ordered_keys: list[str] = []
        for key in keys:
            if key and key in self.providers and key not in ordered_keys:
                ordered_keys.append(key)
        return [self.providers[key] for key in ordered_keys]

    async def generate(
        self,
        *,
        user_prompt: str,
        system_prompt: str = SYSTEM_SAFETY_PROMPT,
        deterministic_fallback_text: str,
        deterministic_fallback_json: Optional[dict[str, Any]] = None,
        json_mode: bool = False,
        contains_sensitive_incident_data: bool = False,
        preferred_provider: Optional[str] = None,
        model_overrides: Optional[dict[str, str]] = None,
        temperature: float = 0.2,
        max_tokens: int = 900,
    ) -> LLMResult:
        safe_prompt = redact_sensitive_fields(user_prompt)
        ordered = self._ordered_providers(preferred_provider)
        # The task-preferred provider and the configured primary provider are
        # trusted routes. Any other provider is a secondary fallback, which
        # requires explicit permission before receiving sensitive incident data.
        trusted_names = {
            name
            for name in (preferred_provider, self.settings.llm_primary_provider)
            if name
        }

        last_err: Optional[str] = None
        for provider in ordered:
            if (
                contains_sensitive_incident_data
                and not self.settings.llm_allow_sensitive_fallback
                and provider.name not in trusted_names
            ):
                # Privacy guard: do not route sensitive incident payload to secondary provider unless explicitly permitted
                last_err = f"{provider.name}: skipped for sensitive incident data"
                continue
            if provider_is_cooling_down(provider.name):
                last_err = f"{provider.name}: cooling down after rate limit"
                continue
            active = provider
            override = (model_overrides or {}).get(provider.name)
            if override and override != getattr(provider, "model", None):
                active = _clone_with_model(provider, override)
            for attempt in range(2):  # 1 retry for transient failures
                try:
                    res = await active.generate_text(
                        system_prompt=system_prompt,
                        user_prompt=safe_prompt,
                        temperature=temperature,
                        max_tokens=max_tokens,
                        json_mode=json_mode,
                    )
                    res.used_fallback = provider.name not in trusted_names
                    return res
                except httpx.HTTPStatusError as exc:
                    status_code = exc.response.status_code if exc.response is not None else None
                    last_err = _sanitize_error(
                        f"{provider.name}(attempt={attempt + 1}): {exc}"
                    )
                    if status_code == 429:
                        retry_after = 60.0
                        try:
                            retry_after = float(exc.response.headers.get("retry-after", "60"))
                        except (TypeError, ValueError):
                            retry_after = 60.0
                        mark_provider_cooldown(provider.name, retry_after)
                        break
                    if status_code in {400, 401, 403, 404}:
                        break  # invalid model/key: fall back instead of retrying
                except (
                    httpx.TimeoutException,
                    httpx.RequestError,
                    ValueError,
                    RuntimeError,
                    KeyError,
                    IndexError,
                    TypeError,
                    AttributeError,
                ) as exc:
                    last_err = _sanitize_error(
                        f"{provider.name}(attempt={attempt + 1}): {exc}"
                    )
                    if isinstance(exc, RuntimeError) and "not configured" in str(exc):
                        break  # Do not retry missing API key

        return LLMResult(
            text=deterministic_fallback_text,
            provider="deterministic_fallback",
            model="rule-grounded-v1",
            used_fallback=True,
            latency_ms=1.0,
            parsed_json=deterministic_fallback_json,
            error=last_err,
        )

    async def stream_chunks(self, text: str) -> AsyncGenerator[str, None]:
        words = text.split(" ")
        buf = []
        for w in words:
            buf.append(w)
            if len(buf) >= 6:
                yield " ".join(buf) + " "
                buf.clear()
        if buf:
            yield " ".join(buf)
