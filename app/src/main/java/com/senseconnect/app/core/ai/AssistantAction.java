package com.senseconnect.app.core.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.senseconnect.app.core.security.AccessControlManager.Capability;

import java.util.Locale;

/**
 * Strict allowlist of in-app actions that the AI Voice Assistant is permitted
 * to propose. Any action outside this enum is rejected by AssistantActionRouter.
 */
public enum AssistantAction {

    NONE("NONE", null, false),
    OPEN_VISION("OPEN_VISION", null, false),
    VISION_READ_DOCUMENT("VISION_READ_DOCUMENT", Capability.CAMERA_OCR, false),
    OPEN_OBSTACLE("OPEN_OBSTACLE", null, false),
    OPEN_COMMUNICATION_STT("OPEN_COMMUNICATION_STT", Capability.MICROPHONE_STT, false),
    OPEN_COMMUNICATION_TTS("OPEN_COMMUNICATION_TTS", null, false),
    OPEN_COMMUNICATION_SIGN("OPEN_COMMUNICATION_SIGN", null, false),
    SHOW_EMERGENCY_CONTACTS("SHOW_EMERGENCY_CONTACTS", Capability.VIEW_EMERGENCY_CONTACTS, false),
    PREPARE_SOS("PREPARE_SOS", Capability.TRIGGER_SOS, true),
    SEND_EMERGENCY_MESSAGE("SEND_EMERGENCY_MESSAGE", Capability.TRIGGER_SOS, true),
    MANAGE_EMERGENCY_CONTACTS("MANAGE_EMERGENCY_CONTACTS", Capability.EDIT_EMERGENCY_CONTACTS, true),
    CHANGE_ACCOUNT_ROLE("CHANGE_ACCOUNT_ROLE", Capability.MANAGE_ACCOUNT, true),
    CHANGE_LANGUAGE("CHANGE_LANGUAGE", Capability.EDIT_ACCESSIBILITY_PROFILE, false),
    TOGGLE_HIGH_CONTRAST("TOGGLE_HIGH_CONTRAST", Capability.EDIT_ACCESSIBILITY_PROFILE, false),
    OPEN_DASHBOARD("OPEN_DASHBOARD", null, false),
    OPEN_ACCESSIBILITY_SETTINGS("OPEN_ACCESSIBILITY_SETTINGS", null, false),
    OPEN_ACCOUNT("OPEN_ACCOUNT", Capability.MANAGE_ACCOUNT, false);

    private final String wireName;
    @Nullable
    private final Capability requiredCapability;
    private final boolean alwaysRequiresConfirmation;

    AssistantAction(
            @NonNull String wireName,
            @Nullable Capability requiredCapability,
            boolean alwaysRequiresConfirmation
    ) {
        this.wireName = wireName;
        this.requiredCapability = requiredCapability;
        this.alwaysRequiresConfirmation = alwaysRequiresConfirmation;
    }

    @NonNull
    public String getWireName() {
        return wireName;
    }

    @Nullable
    public Capability getRequiredCapability() {
        return requiredCapability;
    }

    public boolean isAlwaysRequiresConfirmation() {
        return alwaysRequiresConfirmation;
    }

    /**
     * Strict allowlist lookup. Returns null for unknown/arbitrary actions.
     */
    @Nullable
    public static AssistantAction fromWireName(@Nullable String name) {
        if (name == null || name.trim().isEmpty()) {
            return NONE;
        }
        String normalized = name.trim().toUpperCase(Locale.ROOT);
        for (AssistantAction action : values()) {
            if (action.wireName.equals(normalized)) {
                return action;
            }
        }
        return null;
    }
}
