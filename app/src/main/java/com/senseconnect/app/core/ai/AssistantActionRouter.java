package com.senseconnect.app.core.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.senseconnect.app.core.accessibility.PreferredLanguage;
import com.senseconnect.app.core.security.AccessControlManager;
import com.senseconnect.app.core.security.UserRole;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Safe action-routing policy engine for the AI Voice Assistant.
 * Enforces:
 * 1. Strict allowlist validation (rejects unknown / arbitrary actions)
 * 2. Clarification pass-through (never guesses on ambiguous commands)
 * 3. Role-Based Access Control (AI can NEVER bypass Caregiver restrictions)
 * 4. Parameter sanitization (language codes, boolean toggles)
 * 5. Mandatory explicit confirmation gate for sensitive actions (e.g. SOS)
 */
public final class AssistantActionRouter {

    public static final String PARAM_LANGUAGE = "language";
    public static final String PARAM_ENABLED = "enabled";

    private AssistantActionRouter() {
    }

    @NonNull
    public static ActionRouteDecision evaluate(
            @NonNull AiAssistantResponse response,
            @NonNull UserRole userRole
    ) {
        // 1. Ambiguous request -> ask for clarification without executing anything
        if (response.needsClarification) {
            return new ActionRouteDecision(
                    ActionRouteDecision.Status.NEEDS_CLARIFICATION,
                    AssistantAction.NONE,
                    response.spokenResponse,
                    null
            );
        }

        // 2. Strict allowlist enforcement
        if (response.action == null) {
            return new ActionRouteDecision(
                    ActionRouteDecision.Status.REJECTED_UNKNOWN_ACTION,
                    null,
                    "I cannot perform that action because it is not supported by SenseConnect.",
                    null
            );
        }

        AssistantAction action = response.action;
        if (action == AssistantAction.NONE) {
            return new ActionRouteDecision(
                    ActionRouteDecision.Status.CONVERSATION_ONLY,
                    AssistantAction.NONE,
                    response.spokenResponse,
                    null
            );
        }

        // 3. RBAC enforcement (AI cannot bypass AccessControlManager)
        AccessControlManager.Capability requiredCap = action.getRequiredCapability();
        if (requiredCap != null && !AccessControlManager.isAllowed(userRole, requiredCap)) {
            return new ActionRouteDecision(
                    ActionRouteDecision.Status.DENIED_BY_RBAC,
                    action,
                    buildRbacDenialMessage(action),
                    null
            );
        }

        // 4. Parameter validation for parameterized actions
        Map<String, String> validatedParams = new HashMap<>();
        if (action == AssistantAction.CHANGE_LANGUAGE) {
            String normalizedLang = normalizeLanguageParam(response.getParameter(PARAM_LANGUAGE));
            if (normalizedLang == null) {
                return new ActionRouteDecision(
                        ActionRouteDecision.Status.REJECTED_INVALID_PARAMETERS,
                        action,
                        "Please tell me which language you want: English, Telugu, Hindi, Spanish, or French.",
                        null
                );
            }
            validatedParams.put(PARAM_LANGUAGE, normalizedLang);
        } else if (action == AssistantAction.TOGGLE_HIGH_CONTRAST) {
            String rawEnabled = response.getParameter(PARAM_ENABLED);
            if (rawEnabled == null
                    || (!"true".equalsIgnoreCase(rawEnabled) && !"false".equalsIgnoreCase(rawEnabled))) {
                return new ActionRouteDecision(
                        ActionRouteDecision.Status.REJECTED_INVALID_PARAMETERS,
                        action,
                        "Would you like me to turn high contrast mode on or off?",
                        null
                );
            }
            validatedParams.put(PARAM_ENABLED, rawEnabled.toLowerCase(Locale.ROOT));
        }

        // 5. Mandatory confirmation gate for sensitive actions (SOS, or AI-flagged confirmation)
        if (action.isAlwaysRequiresConfirmation() || response.requiresConfirmation) {
            return new ActionRouteDecision(
                    ActionRouteDecision.Status.NEEDS_CONFIRMATION,
                    action,
                    response.spokenResponse,
                    validatedParams
            );
        }

        return new ActionRouteDecision(
                ActionRouteDecision.Status.EXECUTE_NOW,
                action,
                response.spokenResponse,
                validatedParams
        );
    }

    /**
     * Checks whether a spoken reply explicitly confirms or cancels a pending sensitive action.
     */
    @Nullable
    public static Boolean parseConfirmationReply(@Nullable String spokenText) {
        if (spokenText == null || spokenText.trim().isEmpty()) {
            return null;
        }
        String lower = spokenText.trim().toLowerCase(Locale.ROOT);
        if (lower.equals("yes") || lower.equals("confirm") || lower.equals("proceed")
                || lower.equals("yes please") || lower.equals("do it") || lower.equals("ok")
                || lower.equals("okay") || lower.equals("हाँ") || lower.equals("हां")
                || lower.equals("అవును")) {
            return Boolean.TRUE;
        }
        if (lower.equals("no") || lower.equals("cancel") || lower.equals("stop")
                || lower.equals("abort") || lower.equals("never mind") || lower.equals("don't")
                || lower.equals("नहीं") || lower.equals("रद्द करें") || lower.equals("వద్దు")) {
            return Boolean.FALSE;
        }
        return null;
    }

    @Nullable
    public static String normalizeLanguageParam(@Nullable String raw) {
        if (raw == null || raw.trim().isEmpty()) {
            return null;
        }
        String norm = raw.trim().toLowerCase(Locale.ROOT);
        switch (norm) {
            case "en":
            case "english":
                return PreferredLanguage.ENGLISH.getCode();
            case "hi":
            case "hindi":
            case "हिन्दी":
            case "हिंदी":
                return PreferredLanguage.HINDI.getCode();
            case "te":
            case "telugu":
            case "తెలుగు":
                return PreferredLanguage.TELUGU.getCode();
            case "es":
            case "spanish":
                return PreferredLanguage.SPANISH.getCode();
            case "fr":
            case "french":
                return PreferredLanguage.FRENCH.getCode();
            case "system":
            case "default":
                return PreferredLanguage.SYSTEM.getCode();
            default:
                return null;
        }
    }

    @NonNull
    private static String buildRbacDenialMessage(@NonNull AssistantAction action) {
        switch (action) {
            case VISION_READ_DOCUMENT:
                return "Camera document reading is restricted in Caregiver mode to protect privacy.";
            case OPEN_COMMUNICATION_STT:
                return "Microphone speech recognition is restricted in Caregiver mode to protect privacy.";
            case PREPARE_SOS:
            case SEND_EMERGENCY_MESSAGE:
                return "Triggering emergency SOS or messages is restricted in Caregiver mode. Switch to Primary User in Account settings.";
            case MANAGE_EMERGENCY_CONTACTS:
                return "Modifying emergency contacts is restricted in Caregiver mode.";
            case CHANGE_LANGUAGE:
            case TOGGLE_HIGH_CONTRAST:
                return "Changing accessibility settings is restricted in Caregiver mode.";
            default:
                return "This action is restricted by your current access role.";
        }
    }
}
