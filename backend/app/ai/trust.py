from __future__ import annotations

import re
from dataclasses import dataclass
from typing import Optional
from urllib.parse import urlsplit

from sqlalchemy.orm import Session

from app.models.entities import EmergencyResource, KnowledgeDocument
from app.schemas.dto import (
    CitationItem,
    ClaimVerificationResponse,
    UnsupportedClaim,
    VerifiedClaim,
)

URL_RE = re.compile(r"https?://[^\s<>\"')]+", re.IGNORECASE)
BD_PHONE_RE = re.compile(r"(?<![\d])(?:\+?880|0)\d{9,12}(?![\d])")
CONTEXT_SHORTCODE_RE = re.compile(
    r"(?i)(?:call|dial|hotline|helpline|shortcode|contact(?:s)?|number|care|support)"
    r"[^\d]{0,24}(?<![\d])(\d{3,6})(?![\d])"
)
CONTACT_DIGITS_RE = re.compile(r"\d{3,}")
TRAILING_PUNCTUATION_RE = re.compile(r"[.,;:!?)\]}]+$")
SENTENCE_SPLIT_RE = re.compile(r"(?<=[.!?])\s+|\n+")


@dataclass(frozen=True)
class ExtractedEntity:
    kind: str
    raw: str
    normalized: str


@dataclass(frozen=True)
class TrustSource:
    key: str
    title: str
    publisher: str
    source_url: str
    last_verified: str
    excerpt: str


@dataclass(frozen=True)
class MatchResult:
    entity: ExtractedEntity
    source: Optional[TrustSource]


def normalize_phone(value: str) -> str:
    digits = re.sub(r"\D", "", value)
    if digits.startswith("880") and len(digits) == 13:
        return "0" + digits[3:]
    return digits


def normalize_url(value: str) -> Optional[str]:
    raw = value.strip().rstrip(".,;:!?)]}")
    try:
        parsed = urlsplit(raw)
    except ValueError:
        return None
    if parsed.scheme.lower() not in {"http", "https"} or not parsed.hostname:
        return None
    host = parsed.hostname.lower().rstrip(".")
    if host.startswith("www."):
        host = host[4:]
    path = parsed.path.rstrip("/")
    return f"{host}{path}"


def base_host(host: str) -> str:
    labels = [label for label in host.lower().strip(".").split(".") if label]
    if len(labels) >= 3 and labels[-2] in {"gov", "com", "org", "net", "edu", "co", "ac"} and len(labels[-1]) == 2:
        return ".".join(labels[-3:])
    if len(labels) >= 2:
        return ".".join(labels[-2:])
    return host.lower()


def _contact_variants(value: str) -> set[str]:
    variants: set[str] = set()
    for digits in CONTACT_DIGITS_RE.findall(value):
        variants.add(digits)
        if digits.startswith("880") and len(digits) == 13:
            variants.add("0" + digits[3:])
        if digits.startswith("0") and len(digits) == 11:
            variants.add(digits[1:])
            variants.add("880" + digits[1:])
    return variants


def extract_entities(sentence: str, known_shortcodes: set[str]) -> list[ExtractedEntity]:
    entities: list[ExtractedEntity] = []
    seen: set[tuple[str, str]] = set()

    def add(kind: str, raw: str, normalized: str) -> None:
        key = (kind, normalized or raw)
        if key in seen:
            return
        seen.add(key)
        entities.append(ExtractedEntity(kind=kind, raw=raw.strip(), normalized=normalized))

    for match in URL_RE.finditer(sentence):
        raw = match.group().rstrip(".,;:!?)]}")
        normalized = normalize_url(raw) or ""
        add("url", raw, normalized)

    without_urls = URL_RE.sub(" ", sentence)
    phone_spans: list[tuple[int, int]] = []
    for match in BD_PHONE_RE.finditer(without_urls):
        raw = match.group()
        normalized = normalize_phone(raw)
        if normalized:
            phone_spans.append(match.span())
            add("phone", raw, normalized)

    def overlaps_phone(start: int, end: int) -> bool:
        return any(start < phone_end and end > phone_start for phone_start, phone_end in phone_spans)

    if known_shortcodes:
        shortcode_pattern = re.compile(
            r"(?<![\d])(?:" + "|".join(
                re.escape(code) for code in sorted(known_shortcodes, key=len, reverse=True)
            ) + r")(?![\d])"
        )
        for match in shortcode_pattern.finditer(without_urls):
            if not overlaps_phone(*match.span()):
                add("phone", match.group(), normalize_phone(match.group()))

    for match in CONTEXT_SHORTCODE_RE.finditer(without_urls):
        start, end = match.span(1)
        if not overlaps_phone(start, end):
            raw = match.group(1)
            add("phone", raw, normalize_phone(raw))

    return entities


class ClaimVerifier:
    def __init__(self, db: Session):
        self.allowed_contacts: set[str] = set()
        self.contact_sources: dict[str, TrustSource] = {}
        self.shortcodes: set[str] = set()
        self.url_sources: dict[str, TrustSource] = {}
        self.host_sources: dict[str, TrustSource] = {}
        self._load_sources(db)

    def _load_sources(self, db: Session) -> None:
        docs = (
            db.query(KnowledgeDocument)
            .filter(KnowledgeDocument.is_active.is_(True))
            .all()
        )
        for doc in docs:
            self._register_source(
                TrustSource(
                    key=doc.id,
                    title=doc.title,
                    publisher=doc.publisher,
                    source_url=doc.source_url,
                    last_verified=doc.last_verified,
                    excerpt=(doc.content or "")[:280],
                )
            )

        resources = (
            db.query(EmergencyResource)
            .filter(EmergencyResource.is_verified.is_(True))
            .all()
        )
        for resource in resources:
            variants = _contact_variants(resource.contact_number or "")
            self.allowed_contacts |= variants
            source = TrustSource(
                key=resource.id,
                title=resource.name,
                publisher=resource.category,
                source_url=resource.source_url,
                last_verified=resource.verification_date,
                excerpt=f"{resource.name}: {resource.contact_number}",
            )
            for variant in variants:
                self.contact_sources.setdefault(variant, source)
            self._register_source(source)

        self.shortcodes = {code for code in self.allowed_contacts if len(code) <= 6}

    def _register_source(self, source: TrustSource) -> None:
        normalized = normalize_url(source.source_url)
        if normalized:
            self.url_sources.setdefault(normalized, source)
            host = normalized.split("/", 1)[0]
            self.host_sources.setdefault(base_host(host), source)

    def _match(self, entity: ExtractedEntity) -> Optional[TrustSource]:
        if entity.kind == "url":
            if not entity.normalized:
                return None
            source = self.url_sources.get(entity.normalized)
            if source:
                return source
            host = entity.normalized.split("/", 1)[0]
            return self.host_sources.get(base_host(host))
        if entity.kind == "phone":
            if not entity.normalized or entity.normalized not in self.allowed_contacts:
                return None
            return self.contact_sources.get(entity.normalized)
        return None

    def verify(self, text: str) -> ClaimVerificationResponse:
        verified_claims: list[VerifiedClaim] = []
        unsupported_claims: list[UnsupportedClaim] = []
        citations: dict[str, CitationItem] = {}
        total_entities = 0
        verified_entities = 0

        for raw_sentence in SENTENCE_SPLIT_RE.split(text):
            sentence = raw_sentence.strip()
            if not sentence:
                continue
            entities = extract_entities(sentence, self.shortcodes)
            if not entities:
                continue

            results = [MatchResult(entity=entity, source=self._match(entity)) for entity in entities]
            total_entities += len(results)
            verified_results = [result for result in results if result.source is not None]
            unverified_results = [result for result in results if result.source is None]
            verified_entities += len(verified_results)

            if unverified_results:
                reasons: list[str] = []
                for kind, label in (("url", "URL"), ("phone", "phone/hotline")):
                    failed = [result.entity.raw for result in unverified_results if result.entity.kind == kind]
                    if failed:
                        reasons.append(f"Unverified {label}: {', '.join(failed)}")
                unsupported_claims.append(
                    UnsupportedClaim(
                        claim=sentence[:400],
                        entities=[result.entity.raw for result in unverified_results],
                        reason="; ".join(reasons),
                    )
                )
            else:
                verified_claims.append(
                    VerifiedClaim(
                        claim=sentence[:400],
                        entities=[result.entity.raw for result in results],
                    )
                )

            for result in verified_results:
                source = result.source
                if source is None or source.key in citations:
                    continue
                citations[source.key] = CitationItem(
                    doc_id=source.key,
                    title=source.title,
                    publisher=source.publisher,
                    source_url=source.source_url,
                    last_verified=source.last_verified,
                    score=1.0,
                    excerpt=source.excerpt,
                )

        coverage = 1.0 if total_entities == 0 else round(verified_entities / total_entities, 3)
        return ClaimVerificationResponse(
            verified_claims=verified_claims,
            unsupported_claims=unsupported_claims,
            citations_used=list(citations.values()),
            coverage=coverage,
            checked_entities=total_entities,
            disclaimer=(
                "Verification checks phone numbers and URLs against the verified Bangladesh "
                "knowledge base and emergency resources. It does not validate every factual statement."
            ),
        )
