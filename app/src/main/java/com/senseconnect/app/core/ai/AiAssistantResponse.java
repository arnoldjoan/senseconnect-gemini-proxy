package com.senseconnect.app.core.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

/**
 * Structured response returned by the Gemini AI backend proxy.
 */
public final class AiAssistantResponse {

    @NonNull
    public final String spokenResponse;
    @NonNull
    public final String rawActionName;
    @Nullable
    public final AssistantAction action;
    @NonNull
    public final Map<String, String> parameters;
    public final boolean requiresConfirmation;
    public final boolean needsClarification;

    public AiAssistantResponse(
            @NonNull String spokenResponse,
            @NonNull String rawActionName,
            @Nullable AssistantAction action,
            @Nullable Map<String, String> parameters,
            boolean requiresConfirmation,
            boolean needsClarification
    ) {
        this.spokenResponse = spokenResponse;
        this.rawActionName = rawActionName;
        this.action = action;
        this.parameters = parameters == null
                ? Collections.emptyMap()
                : Collections.unmodifiableMap(new HashMap<>(parameters));
        this.requiresConfirmation = requiresConfirmation;
        this.needsClarification = needsClarification;
    }

    @Nullable
    public String getParameter(@NonNull String key) {
        return parameters.get(key);
    }
}
