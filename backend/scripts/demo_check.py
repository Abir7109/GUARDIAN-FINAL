"""Judge-readiness check for the Guardian AI demo.

Runs a bounded end-to-end check against a running backend. It never starts a
server, never seeds, and never performs an external action; it only reads and
asks the AI endpoints to explain a seeded incident.

Usage (from E:\\GUARDIAN):
    $env:PYTHONPATH="backend"; python backend/scripts/demo_check.py
    $env:PYTHONPATH="backend"; python backend/scripts/demo_check.py --base-url https://guardian-api-edy8.onrender.com

Exit codes:
    0 = all checks passed
    1 = one or more checks failed
    2 = unexpected script error
"""

from __future__ import annotations

import argparse
import json
import sys
import time
import urllib.error
import urllib.parse
import urllib.request
from dataclasses import dataclass, field
from datetime import datetime, timezone
from typing import Any, Optional

DEFAULT_BASE_URL = "http://127.0.0.1:8000"
DEFAULT_ADMIN_EMAIL = "admin@guardianai.app"
DEFAULT_ADMIN_PASSWORD = "GuardianAdmin!2026"
DEMO_EMERGENCY_WINDOW_MINUTES = 30
SEEDED_RAW_COORDINATES = ("23.7501", "90.3802", "23.7465", "90.3760")


@dataclass
class Check:
    name: str
    passed: bool
    detail: str
    hint: str = ""


@dataclass
class Client:
    base_url: str
    timeout: float
    token: str = ""

    def request(
        self,
        method: str,
        path: str,
        body: Optional[dict[str, Any]] = None,
        params: Optional[dict[str, Any]] = None,
    ) -> Any:
        url = self.base_url.rstrip("/") + path
        if params:
            url += "?" + urllib.parse.urlencode(params)
        data = json.dumps(body).encode("utf-8") if body is not None else None
        headers = {"Accept": "application/json"}
        if data is not None:
            headers["Content-Type"] = "application/json"
        if self.token:
            headers["Authorization"] = f"Bearer {self.token}"
        req = urllib.request.Request(url, data=data, headers=headers, method=method)
        try:
            with urllib.request.urlopen(req, timeout=self.timeout) as resp:
                raw = resp.read().decode("utf-8")
        except urllib.error.HTTPError as exc:
            raw = exc.read().decode("utf-8", errors="replace")
            raise RuntimeError(f"{method} {path} -> HTTP {exc.code}: {raw[:400]}") from exc
        except urllib.error.URLError as exc:
            raise RuntimeError(f"{method} {path} -> unreachable: {exc.reason}") from exc
        if not raw:
            return None
        try:
            return json.loads(raw)
        except json.JSONDecodeError as exc:
            raise RuntimeError(f"{method} {path} -> non-JSON response: {raw[:200]}") from exc


def _age_minutes(iso_value: Optional[str]) -> Optional[float]:
    if not iso_value:
        return None
    value = iso_value.replace("Z", "+00:00")
    try:
        parsed = datetime.fromisoformat(value)
    except ValueError:
        return None
    if parsed.tzinfo is None:
        parsed = parsed.replace(tzinfo=timezone.utc)
    return (datetime.now(timezone.utc) - parsed).total_seconds() / 60.0


def run_checks(args: argparse.Namespace) -> list[Check]:
    client = Client(args.base_url, args.timeout)
    checks: list[Check] = []

    def add(name: str, passed: bool, detail: str, hint: str = "") -> bool:
        checks.append(Check(name, passed, detail, hint))
        return passed

    try:
        health = client.request("GET", "/health")
        add(
            "Backend health",
            isinstance(health, dict) and health.get("status") == "ok",
            f"status={health.get('status') if isinstance(health, dict) else health}",
            "Start the backend: $env:PYTHONPATH=\"backend\"; python -m uvicorn app.main:app --host 127.0.0.1 --port 8000",
        )
    except RuntimeError as exc:
        add("Backend health", False, str(exc), "Start the backend before running this check.")
        return checks

    try:
        login = client.request(
            "POST",
            "/api/v1/auth/login",
            body={"email": args.admin_email, "password": args.admin_password},
        )
        client.token = (login or {}).get("access_token", "")
        add(
            "Admin login",
            bool(client.token),
            f"role={login.get('role', 'unknown')}" if login else "no response",
            "Verify BOOTSTRAP_ADMIN_EMAIL/PASSWORD or the seeded admin account.",
        )
    except RuntimeError as exc:
        add("Admin login", False, str(exc), "Check the admin credentials.")
        return checks

    live_map: dict[str, Any] = {}
    emergency: dict[str, Any] = {}
    try:
        live_map = client.request("GET", "/api/v1/admin/guard/live-map")
        emergencies = live_map.get("emergencies") or []
        devices = live_map.get("devices") or []
        emergency = emergencies[0] if emergencies else {}
        fresh = _age_minutes(emergency.get("occurred_at")) if emergency else None
        window_ok = fresh is not None and fresh <= DEMO_EMERGENCY_WINDOW_MINUTES
        add(
            "Live-map emergency",
            bool(emergencies) and window_ok,
            (
                f"{len(emergencies)} emergency case(s), {len(devices)} device(s), "
                f"latest age={fresh:.1f}m" if fresh is not None else "no emergency case"
            ),
            "Re-run the demo seed to refresh timestamps: $env:PYTHONPATH=\"backend\"; python backend/scripts/seed_demo.py",
        )
    except RuntimeError as exc:
        add("Live-map emergency", False, str(exc), "Sign in and check the Guard live map.")

    if emergency:
        try:
            brief = client.request(
                "GET",
                "/api/v1/admin/ai/emergency-brief",
                params={"incident_id": emergency["incident_id"]},
            )
            text = json.dumps(brief)
            no_raw_coords = not any(coord in text for coord in SEEDED_RAW_COORDINATES)
            sources = brief.get("sources") or []
            passed = (
                brief.get("severity") in {"high", "critical"}
                and brief.get("confidence") in {"high", "medium"}
                and len(brief.get("bullets") or []) >= 3
                and bool(sources)
                and bool(brief.get("grounded"))
                and no_raw_coords
            )
            add(
                "Sentinel emergency brief",
                passed,
                (
                    f"{brief.get('severity')}/{brief.get('confidence')}, "
                    f"bullets={len(brief.get('bullets') or [])}, "
                    f"sources={len(sources)}, raw_coords={'yes' if not no_raw_coords else 'no'}"
                ),
                "AI endpoint failed or returned a stale/ungrounded brief.",
            )
        except RuntimeError as exc:
            add("Sentinel emergency brief", False, str(exc), "Check /admin/ai/emergency-brief.")

        try:
            dossier = client.request(
                "POST",
                "/api/v1/ai/incident-agent",
                body={
                    "incident_id": emergency["incident_id"],
                    "language": "en",
                    "include_guard_context": True,
                },
            )
            citations = dossier.get("citations") or []
            draft = dossier.get("draft") or ""
            readiness = dossier.get("readiness") or {}
            passed = (
                readiness.get("score", 0) >= 70
                and len(citations) >= 3
                and "DRAFT ONLY" in draft
                and bool(dossier.get("requires_confirmation"))
                and len(dossier.get("timeline") or []) >= 3
            )
            add(
                "Incident-agent dossier",
                passed,
                (
                    f"readiness={readiness.get('score')} ({readiness.get('level')}), "
                    f"citations={len(citations)}, timeline={len(dossier.get('timeline') or [])}, "
                    f"requires_confirmation={dossier.get('requires_confirmation')}"
                ),
                "Check /ai/incident-agent and the seeded case file/evidence.",
            )
        except RuntimeError as exc:
            add("Incident-agent dossier", False, str(exc), "Check /ai/incident-agent.")

        try:
            briefing = client.request("GET", "/api/v1/admin/ai/briefing")
            briefing_text = (briefing.get("briefing") or "").strip()
            add(
                "Ops briefing",
                len(briefing_text) >= 80 and "Recommended" in briefing_text,
                (
                    f"chars={len(briefing_text)}, "
                    f"provider={briefing.get('provider_used')}, "
                    f"fallback={briefing.get('used_fallback')}"
                ),
                "Check /admin/ai/briefing (rate limited).",
            )
        except RuntimeError as exc:
            add("Ops briefing", False, str(exc), "Check /admin/ai/briefing.")

    try:
        fake = client.request(
            "POST",
            "/api/v1/ai/verify-claims",
            body={
                "text": (
                    "Call 01399999999 and visit https://fake-guardian-help.example.com "
                    "to recover your phone."
                )
            },
        )
        unsupported = fake.get("unsupported_claims") or []
        fake_text = json.dumps(unsupported)
        caught = bool(unsupported) and (
            "01399999999" in fake_text or "fake-guardian-help" in fake_text
        )
        add(
            "Trust layer blocks fakes",
            caught,
            f"unsupported={len(unsupported)}, coverage={fake.get('coverage')}",
            "The claim verifier must flag fake phone numbers/URLs.",
        )
    except RuntimeError as exc:
        add("Trust layer blocks fakes", False, str(exc), "Check /ai/verify-claims.")

    try:
        real = client.request(
            "POST",
            "/api/v1/ai/verify-claims",
            body={
                "text": (
                    "Call 999 for an emergency and file an online GD at "
                    "https://gd.police.gov.bd/."
                )
            },
        )
        verified = real.get("verified_claims") or []
        add(
            "Trust layer verifies real sources",
            bool(verified),
            f"verified={len(verified)}, unsupported={len(real.get('unsupported_claims') or [])}",
            "Check the verified knowledge base includes the 999 and online GD documents.",
        )
    except RuntimeError as exc:
        add("Trust layer verifies real sources", False, str(exc), "Check /ai/verify-claims.")

    try:
        monitoring = client.request("GET", "/api/v1/admin/ai-monitoring")
        stats = monitoring.get("ai_stats") or {}
        add(
            "AI monitoring",
            isinstance(stats.get("total_requests"), int),
            f"requests={stats.get('total_requests')}, fallbacks={stats.get('fallback_requests')}",
            "Check /admin/ai-monitoring.",
        )
    except RuntimeError as exc:
        add("AI monitoring", False, str(exc), "Check /admin/ai-monitoring.")

    return checks


def parse_args() -> argparse.Namespace:
    parser = argparse.ArgumentParser(description="Check Guardian AI demo readiness.")
    parser.add_argument("--base-url", default=DEFAULT_BASE_URL)
    parser.add_argument("--admin-email", default=DEFAULT_ADMIN_EMAIL)
    parser.add_argument("--admin-password", default=DEFAULT_ADMIN_PASSWORD)
    parser.add_argument("--timeout", type=float, default=90.0)
    return parser.parse_args()


def main() -> int:
    args = parse_args()
    started = time.perf_counter()
    print("Guardian AI demo readiness")
    print(f"Target: {args.base_url}")
    print("-" * 72)
    try:
        checks = run_checks(args)
    except Exception as exc:  # noqa: BLE001 - report instead of crashing a demo check
        print(f"UNEXPECTED ERROR: {exc}")
        return 2

    for check in checks:
        status = "PASS" if check.passed else "FAIL"
        print(f"[{status}] {check.name}: {check.detail}")
        if not check.passed and check.hint:
            print(f"       hint: {check.hint}")

    passed = sum(1 for check in checks if check.passed)
    elapsed = time.perf_counter() - started
    print("-" * 72)
    print(f"{passed}/{len(checks)} checks passed in {elapsed:.1f}s")
    if passed == len(checks):
        print("Verdict: READY")
        return 0
    print("Verdict: NOT READY")
    return 1


if __name__ == "__main__":
    sys.exit(main())
