from __future__ import annotations

import logging
from functools import lru_cache
from pathlib import Path
from typing import List

from cryptography.fernet import Fernet
from pydantic import field_validator
from pydantic_settings import BaseSettings, SettingsConfigDict

logger = logging.getLogger(__name__)

DEFAULT_JWT_SECRET = "dev-only-change-in-production-guardian-ai-secret-64-chars-minimum"


class Settings(BaseSettings):
    model_config = SettingsConfigDict(
        env_file=("backend/.env", ".env"),
        env_file_encoding="utf-8",
        extra="ignore",
    )

    app_name: str = "Guardian AI API"
    app_env: str = "development"
    database_url: str = "sqlite:///./backend/guardian_ai.db"
    database_url_unpooled: str = ""
    redis_url: str = "redis://localhost:6379/0"

    jwt_secret: str = DEFAULT_JWT_SECRET
    jwt_algorithm: str = "HS256"
    access_token_expire_minutes: int = 60
    refresh_token_expire_days: int = 14

    # Guardian Admin Control: short-lived revocable admin sessions and per-action
    # biometric step-up challenges. Kept separate from regular user tokens.
    admin_access_token_expire_minutes: int = 12
    admin_session_idle_minutes: int = 20
    admin_session_absolute_hours: int = 12
    admin_mfa_token_expire_minutes: int = 5
    admin_step_up_ttl_seconds: int = 60
    admin_device_enrollment_ttl_seconds: int = 300
    admin_login_max_failures: int = 8
    admin_login_lockout_minutes: int = 15
    admin_auth_failure_window_minutes: int = 15
    admin_push_tick_seconds: float = 3.0
    admin_push_max_attempts: int = 5
    admin_push_retry_backoff_seconds: int = 30

    # Optional Fernet base64 key; deterministic derived dev key used if omitted in dev
    field_encryption_key: str = ""

    # Bootstrap admin is only created when a password is provided. In development/test
    # a well-known dev password is allowed; production must set this explicitly.
    bootstrap_admin_email: str = "admin@guardianai.app"
    bootstrap_admin_password: str = ""

    # LLM Provider Configuration. Free-tier model defaults only; the legacy
    # llama-3.3 models are enterprise-only on Groq and gemini-2.5-flash now
    # routes to Flash-Lite, so both defaults were refreshed.
    groq_api_key: str = ""
    gemini_api_key: str = ""
    groq_model: str = "openai/gpt-oss-120b"
    gemini_model: str = "gemini-3.5-flash-lite"
    llm_primary_provider: str = "groq"
    llm_fallback_provider: str = "gemini"
    llm_allow_sensitive_fallback: bool = False
    llm_timeout_seconds: float = 20.0
    sentinel_brief_cache_ttl_seconds: int = 45

    # Admin Autopilot (manual arm; free-tier LLM budget guard)
    autopilot_tick_seconds: int = 60
    autopilot_takeover_cycle_seconds: int = 15
    autopilot_daily_token_budget: int = 120_000
    autopilot_daily_call_budget: int = 60
    autopilot_min_llm_interval_seconds: int = 90
    autopilot_max_actions_per_hour: int = 6
    autopilot_device_cooldown_minutes: int = 10
    autopilot_offline_threshold_minutes: int = 30
    autopilot_provider: str = "gemini"
    autopilot_model: str = "gemini-3.5-flash-lite"
    autopilot_fallback_model: str = "openai/gpt-oss-20b"
    autopilot_allow_paid_fallback: bool = False

    # Uninstall / stopped-reporting watch. Android has no uninstall callback, so
    # the backend checks FCM token validity periodically and flags devices whose
    # telemetry goes silent long enough to warrant an admin follow-up.
    uninstall_presence_check_hours: int = 6
    uninstall_silence_hours: int = 24
    uninstall_watch_tick_seconds: int = 300
    uninstall_watch_startup_grace_seconds: int = 1200
    # Forced-shutdown ("dark device") watch. Android 1.6.16+ sends a presence
    # ping while armed; if it stops, the phone was switched off / killed while
    # Guard was on. Older app versions never send presence, so they are ignored.
    guard_dark_watch_enabled: bool = True
    guard_dark_watch_tick_seconds: int = 20
    guard_dark_watch_startup_grace_seconds: int = 120
    guard_dark_armed_timeout_seconds: int = 150
    guard_dark_lockdown_timeout_seconds: int = 70
    guard_dark_cooldown_minutes: int = 30
    guard_dark_max_detection_lag_seconds: int = 600

    # Emergency-contact escalation. TextBee (SMS through an Android SIM
    # gateway) is the default live provider; Twilio remains available for
    # voice + SMS. Tests must explicitly select "mock". A live provider with
    # missing credentials records a visible failure instead of pretending the
    # escalation succeeded.
    emergency_provider: str = "textbee"
    textbee_api_key: str = ""
    textbee_device_id: str = ""
    textbee_base_url: str = "https://api.textbee.dev"
    twilio_account_sid: str = ""
    twilio_auth_token: str = ""
    twilio_voice_from: str = ""
    twilio_messaging_service_sid: str = ""
    twilio_sms_from: str = ""
    twilio_validate_signature: bool = True
    emergency_voice_language: str = "bn-IN"
    emergency_voice_name: str = "Google.bn-IN-Wavenet-A"
    emergency_link_ttl_hours: int = 72
    gd_intake_link_ttl_hours: int = 72
    gd_final_link_ttl_hours: int = 72
    emergency_pdf_font_path: str = ""

    allowed_origins: str = "http://localhost:3000,http://127.0.0.1:3000"
    # Canonical public origin used to build expiring photo-link URLs (e.g.
    # https://guardian-api-edy8.onrender.com). When blank the link host is taken
    # from the incoming request's Host header, which is wrong behind proxies or
    # dev tunnels. Production must set this so delivered links always resolve.
    public_base_url: str = ""
    knowledge_base_path: str = "knowledge_base/processed/verified_documents.json"
    ml_models_dir: str = "ml/models"

    # Tester diagnostics ingest. The Android client sends the same key in the
    # X-Guard-Log-Key header. Override this before sharing builds with testers.
    # Disabled by default so device logs are neither stored nor mirrored to disk.
    guard_log_ingest_key: str = "guardian-tester-logs"
    device_log_ingest_enabled: bool = False
    device_log_dir: str = "backend/logs/device-logs"
    device_log_retention_days: int = 14

    # Firebase Cloud Messaging. Provide a service-account JSON (raw or base64)
    # plus the project id to enable real push. Without these, admin messages are
    # stored and delivered on the next telemetry sync instead (no crashes).
    fcm_project_id: str = ""
    fcm_service_account_json: str = ""

    @field_validator("database_url", "database_url_unpooled")
    @classmethod
    def _normalize_database_url(cls, value: str) -> str:
        """Accept Render/Heroku/Neon-style PostgreSQL URLs with the psycopg driver."""
        if value.startswith("postgres://"):
            return "postgresql+psycopg://" + value[len("postgres://") :]
        if value.startswith("postgresql://"):
            return "postgresql+psycopg://" + value[len("postgresql://") :]
        return value

    @property
    def migration_database_url(self) -> str:
        return self.database_url_unpooled or self.database_url

    @property
    def is_production(self) -> bool:
        return self.app_env.strip().lower() in {"production", "prod"}

    def validate_for_environment(self) -> None:
        """Fail fast on insecure configuration in production, warn loudly elsewhere."""
        if not self.is_production:
            if self.jwt_secret == DEFAULT_JWT_SECRET:
                logger.warning("Using the bundled development JWT secret; set JWT_SECRET before deploying.")
            if not self.field_encryption_key:
                logger.warning("FIELD_ENCRYPTION_KEY is unset; using the derived development key.")
            return

        problems: list[str] = []
        weak_markers = ("change_me", "changeme", "replace_me", "your-secret")
        if (
            self.jwt_secret == DEFAULT_JWT_SECRET
            or len(self.jwt_secret) < 32
            or any(marker in self.jwt_secret.lower() for marker in weak_markers)
        ):
            problems.append("JWT_SECRET must be a unique secret of at least 32 characters")
        try:
            Fernet(self.field_encryption_key)
        except Exception:  # noqa: BLE001 - surface any malformed key as config error
            problems.append("FIELD_ENCRYPTION_KEY must be a valid Fernet key")
        if self.database_url.startswith("sqlite"):
            problems.append("DATABASE_URL must point to PostgreSQL in production")
        if problems:
            raise RuntimeError("Insecure production configuration: " + "; ".join(problems))

    @property
    def cors_origins(self) -> List[str]:
        return [o.strip() for o in self.allowed_origins.split(",") if o.strip()]

    @property
    def fcm_configured(self) -> bool:
        return bool(self.fcm_project_id.strip() and self.fcm_service_account_json.strip())

    @property
    def kb_file(self) -> Path:
        return Path(self.knowledge_base_path)


@lru_cache(maxsize=1)
def get_settings() -> Settings:
    return Settings()
