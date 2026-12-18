package com.senseconnect.app.core.ai;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonSyntaxException;

import java.util.HashMap;
import java.util.Map;

/**
 * Safely parses structured JSON output from the AI backend proxy into an
 * AiAssistantResponse, stripping optional markdown code fences and validating
 * every field strictly.
 */
public final class AiResponseParser {

    private AiResponseParser() {
    }

    @Nullable
    public static AiAssistantResponse parse(@Nullable String rawBody) {
        if (rawBody == null || rawBody.trim().isEmpty()) {
            return null;
        }
        String cleaned = stripCodeFences(rawBody.trim());
        try {
            JsonElement rootElement = JsonParser.parseString(cleaned);
            if (!rootElement.isJsonObject()) {
                return null;
            }
            JsonObject obj = rootElement.getAsJsonObject();

            String spoken = getString(obj, "spokenResponse", "");
            if (spoken.isEmpty()) {
                spoken = getString(obj, "reply", "");
            }
            if (spoken.isEmpty()) {
                return null;
            }

            String rawAction = getString(obj, "action", "NONE");
            AssistantAction resolved = AssistantAction.fromWireName(rawAction);

            Map<String, String> params = new HashMap<>();
            if (obj.has("parameters") && obj.get("parameters").isJsonObject()) {
                JsonObject paramObj = obj.getAsJsonObject("parameters");
                for (Map.Entry<String, JsonElement> entry : paramObj.entrySet()) {
                    if (entry.getValue() != null && entry.getValue().isJsonPrimitive()) {
                        params.put(entry.getKey(), entry.getValue().getAsString().trim());
                    }
                }
            }

            boolean requiresConfirmation = getBoolean(obj, "requiresConfirmation", false);
            boolean needsClarification = getBoolean(obj, "needsClarification", false);

            return new AiAssistantResponse(
                    spoken,
                    rawAction,
                    resolved,
                    params,
                    requiresConfirmation,
                    needsClarification
            );
        } catch (JsonSyntaxException | IllegalStateException e) {
            return null;
        }
    }

    @NonNull
    private static String stripCodeFences(@NonNull String input) {
        String text = input.trim();
        if (text.startsWith("```")) {
            int firstNewline = text.indexOf('\n');
            if (firstNewline > 0) {
                text = text.substring(firstNewline + 1);
            }
            if (text.endsWith("```")) {
                text = text.substring(0, text.length() - 3);
            }
        }
        return text.trim();
    }

    @NonNull
    private static String getString(JsonObject obj, String key, String fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return fallback;
        }
        String val = obj.get(key).getAsString();
        return val != null ? val.trim() : fallback;
    }

    private static boolean getBoolean(JsonObject obj, String key, boolean fallback) {
        if (!obj.has(key) || obj.get(key).isJsonNull() || !obj.get(key).isJsonPrimitive()) {
            return fallback;
        }
        try {
            return obj.get(key).getAsBoolean();
        } catch (Exception e) {
            return fallback;
        }
    }
}
