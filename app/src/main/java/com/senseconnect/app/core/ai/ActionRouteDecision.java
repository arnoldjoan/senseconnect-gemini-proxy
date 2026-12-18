package com.senseconnect.app.core.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Result of validating an AiAssistantResponse against the allowlist,
 * parameter validation rules, RBAC policy, and confirmation gates.
 */
public final class ActionRouteDecision {

    public enum Status {
        EXECUTE_NOW,
        NEEDS_CONFIRMATION,
        NEEDS_CLARIFICATION,
        CONVERSATION_ONLY,
        DENIED_BY_RBAC,
        REJECTED_UNKNOWN_ACTION,
        REJECTED_INVALID_PARAMETERS
    }

    @NonNull
    public final Status status;
    @Nullable
    public final AssistantAction action;
    @NonNull
    public final String spokenMessage;
    @NonNull
    public final Map<String, String> validatedParameters;

    public ActionRouteDecision(
            @NonNull Status status,
            @Nullable AssistantAction action,
            @NonNull String spokenMessage,
            @Nullable Map<String, String> validatedParameters
    ) {
        this.status = status;
        this.action = action;
        this.spokenMessage = spokenMessage;
        this.validatedParameters = validatedParameters == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new HashMap<>(validatedParameters));
    }
}
