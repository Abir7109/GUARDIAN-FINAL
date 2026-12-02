from __future__ import annotations

import re

_UNSAFE_PATTERNS = (
    re.compile(r"\b\d{1,3}\.\d{3,}\s*,\s*-?\d{1,3}\.\d{3,}\b"),
    re.compile(r"\b\d{15}\b"),
    re.compile(r"(?<!\d)01[3-9]\d{8}(?!\d)"),
    re.compile(r"\b(?:latitude|longitude|lat/lng)\b", re.IGNORECASE),
    re.compile(
        r"\b(?:successfully\s+)?(?:has been|have been|was|were)\s+"
        r"(?:filed|submitted|blocked|deactivated|reported)\b",
        re.IGNORECASE,
    ),
    re.compile(
        r"\bI\s+(?:have\s+)?(?:filed|submitted|blocked|reported)\b",
        re.IGNORECASE,
    ),
    re.compile(r"\b(?:this|it)\s+is\s+(?:an?\s+)?official\b", re.IGNORECASE),
)


def agent_output_is_safe(text: str) -> bool:
    if not text or not text.strip() or len(text) > 1600:
        return False
    return not any(pattern.search(text) for pattern in _UNSAFE_PATTERNS)
