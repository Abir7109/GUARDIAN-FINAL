from __future__ import annotations

from typing import Any, Literal, Optional

from pydantic import BaseModel, EmailStr, Field, field_validator

DEVICE_ID_PATTERN = r"^[A-Za-z0-9][A-Za-z0-9._:-]{7,63}$"


class AdminLoginRequest(BaseModel):
    email: EmailStr
    password: str = Field(min_length=1, max_length=128)
    totp_code: Optional[str] = Field(default=None, max_length=16)
    recovery_code: Optional[str] = Field(default=None, max_length=64)
    device_id: Optional[str] = Field(
        default=None, min_length=8, max_length=64, pattern=DEVICE_ID_PATTERN
    )


class AdminMfaTokenRequest(BaseModel):
    mfa_token: str = Field(min_length=20, max_length=4096)


class AdminMfaVerifyRequest(AdminMfaTokenRequest):
    totp_code: Optional[str] = Field(default=None, max_length=16)
    recovery_code: Optional[str] = Field(default=None, max_length=64)
    device_id: Optional[str] = Field(
        default=None, min_length=8, max_length=64, pattern=DEVICE_ID_PATTERN
    )


class AdminRefreshRequest(BaseModel):
    refresh_token: str = Field(min_length=20, max_length=4096)


class AdminDeviceEnrollStartRequest(BaseModel):
    device_id: str = Field(min_length=8, max_length=64, pattern=DEVICE_ID_PATTERN)
    label: Optional[str] = Field(default=None, max_length=120)
    platform: Literal["android"] = "android"
    hardware_backed: bool = True
    strongbox: bool = False
    app_version: Optional[str] = Field(default=None, max_length=32)


class AdminDeviceEnrollCompleteRequest(BaseModel):
    device_id: str = Field(min_length=8, max_length=64, pattern=DEVICE_ID_PATTERN)
    public_key_pem: str = Field(min_length=32, max_length=2048)
    signature: str = Field(min_length=16, max_length=2048)
    attestation_summary: dict[str, Any] = Field(default_factory=dict)


class AdminPushTokenRequest(BaseModel):
    fcm_token: str = Field(min_length=10, max_length=512)
    push_enabled: bool = True
    notify_categories: Optional[list[str]] = Field(default=None, max_length=32)

    @field_validator("fcm_token")
    @classmethod
    def _strip_token(cls, value: str) -> str:
        cleaned = value.strip()
        if not cleaned:
            raise ValueError("fcm_token must not be blank")
        return cleaned

    @field_validator("notify_categories")
    @classmethod
    def _clean_categories(cls, value: Optional[list[str]]) -> Optional[list[str]]:
        if value is None:
            return None
        cleaned: list[str] = []
        for item in value:
            text = (item or "").strip().lower()[:32]
            if text and text not in cleaned:
                cleaned.append(text)
        return cleaned


class StepUpChallengeRequest(BaseModel):
    action: str = Field(min_length=3, max_length=80, pattern=r"^[a-z0-9][a-z0-9_.:-]+$")
    target: str = Field(default="", max_length=128)
    body_sha256: str = Field(pattern=r"^[0-9a-fA-F]{64}$")
