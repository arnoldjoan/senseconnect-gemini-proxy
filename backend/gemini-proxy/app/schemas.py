from enum import Enum
from typing import Dict, List, Literal, Optional

from pydantic import BaseModel, Field, field_validator


class AllowedAction(str, Enum):
    NONE = "NONE"
    OPEN_VISION = "OPEN_VISION"
    VISION_READ_DOCUMENT = "VISION_READ_DOCUMENT"
    OPEN_OBSTACLE = "OPEN_OBSTACLE"
    OPEN_COMMUNICATION_STT = "OPEN_COMMUNICATION_STT"
    OPEN_COMMUNICATION_TTS = "OPEN_COMMUNICATION_TTS"
    OPEN_COMMUNICATION_SIGN = "OPEN_COMMUNICATION_SIGN"
    SHOW_EMERGENCY_CONTACTS = "SHOW_EMERGENCY_CONTACTS"
    PREPARE_SOS = "PREPARE_SOS"
    SEND_EMERGENCY_MESSAGE = "SEND_EMERGENCY_MESSAGE"
    MANAGE_EMERGENCY_CONTACTS = "MANAGE_EMERGENCY_CONTACTS"
    CHANGE_ACCOUNT_ROLE = "CHANGE_ACCOUNT_ROLE"
    CHANGE_LANGUAGE = "CHANGE_LANGUAGE"
    TOGGLE_HIGH_CONTRAST = "TOGGLE_HIGH_CONTRAST"
    OPEN_DASHBOARD = "OPEN_DASHBOARD"
    OPEN_ACCESSIBILITY_SETTINGS = "OPEN_ACCESSIBILITY_SETTINGS"
    OPEN_ACCOUNT = "OPEN_ACCOUNT"


SENSITIVE_CONFIRMATION_ACTIONS = {
    AllowedAction.PREPARE_SOS,
    AllowedAction.SEND_EMERGENCY_MESSAGE,
    AllowedAction.MANAGE_EMERGENCY_CONTACTS,
    AllowedAction.CHANGE_ACCOUNT_ROLE,
}


class HistoryTurn(BaseModel):
    role: Literal["user", "model"]
    text: str = Field(..., min_length=1, max_length=1500)


class ChatRequest(BaseModel):
    message: str = Field(..., min_length=1, max_length=2000)
    language: str = Field(default="en", max_length=16)
    userRole: str = Field(default="primary_user", max_length=32)
    history: List[HistoryTurn] = Field(default_factory=list, max_length=12)

    @field_validator("message")
    @classmethod
    def strip_message(cls, value: str) -> str:
        cleaned = value.strip()
        if not cleaned:
            raise ValueError("message must not be blank")
        return cleaned

    @field_validator("language")
    @classmethod
    def normalize_language(cls, value: str) -> str:
        cleaned = value.strip().lower()
        return cleaned if cleaned in {"en", "hi", "te", "es", "fr", "system"} else "en"

    @field_validator("userRole")
    @classmethod
    def normalize_role(cls, value: str) -> str:
        cleaned = value.strip().lower()
        return cleaned if cleaned in {"primary_user", "caregiver"} else "primary_user"


class ActionParameters(BaseModel):
    language: Optional[str] = Field(default=None, description="Target language code: en, hi, te, es, fr")
    enabled: Optional[str] = Field(default=None, description="Boolean string: true or false")


class GeminiStructuredOutput(BaseModel):
    spokenResponse: str = Field(..., description="Short, clear spoken reply for the user.")
    action: AllowedAction = Field(default=AllowedAction.NONE)
    parameters: Optional[ActionParameters] = Field(default=None)
    requiresConfirmation: bool = Field(default=False)
    needsClarification: bool = Field(default=False)


class ChatResponse(BaseModel):
    spokenResponse: str
    action: AllowedAction
    parameters: Dict[str, str] = Field(default_factory=dict)
    requiresConfirmation: bool = False
    needsClarification: bool = False
    model: str = ""


class HealthResponse(BaseModel):
    status: Literal["ok", "degraded"]
    service: str
    model: str
    configuredModel: str = ""
    apiKeyConfigured: bool
