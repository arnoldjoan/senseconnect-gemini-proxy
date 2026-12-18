package com.senseconnect.app.core.ai;

import android.content.Context;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import com.google.firebase.auth.FirebaseAuth;
import com.google.firebase.auth.FirebaseUser;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.senseconnect.app.BuildConfig;
import com.senseconnect.app.core.firebase.FirebaseStatusHelper;
import com.senseconnect.app.core.security.UserRole;
import com.senseconnect.app.core.utils.AppExecutors;
import com.senseconnect.app.data.local.SecurePreferences;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.SocketTimeoutException;
import java.net.URI;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Real HTTPS client for the SenseConnect FastAPI Gemini Backend Proxy.
 * - Stores proxy URL securely via Android Keystore (SecurePreferences) or BuildConfig.
 * - Keeps Gemini API keys completely out of Android source and APK.
 * - Supports base URL normalization to /chat and /health endpoints.
 * - Attaches Firebase ID token when signed in.
 * - Handles network errors, timeouts, quota limits (429), missing server key (503), and cancellation.
 */
public class GeminiProxyClient {

    public enum ErrorType {
        NOT_CONFIGURED,
        INSECURE_URL,
        NETWORK_ERROR,
        TIMEOUT,
        UNAUTHORIZED,
        RATE_LIMITED,
        SERVICE_UNAVAILABLE,
        SERVER_ERROR,
        INVALID_RESPONSE
    }

    public static final class ChatCallOutcome {
        @Nullable
        public final AiAssistantResponse response;
        @Nullable
        public final ErrorType errorType;
        @Nullable
        public final String errorDetail;

        private ChatCallOutcome(
                @Nullable AiAssistantResponse response,
                @Nullable ErrorType errorType,
                @Nullable String errorDetail
        ) {
            this.response = response;
            this.errorType = errorType;
            this.errorDetail = errorDetail;
        }

        public static ChatCallOutcome success(@NonNull AiAssistantResponse response) {
            return new ChatCallOutcome(response, null, null);
        }

        public static ChatCallOutcome failure(@NonNull ErrorType errorType, @Nullable String detail) {
            return new ChatCallOutcome(null, errorType, detail);
        }
    }

    public static final class HealthStatus {
        public final boolean reachable;
        public final boolean apiKeyConfigured;
        @NonNull
        public final String model;
        @Nullable
        public final String errorMessage;

        public HealthStatus(
                boolean reachable,
                boolean apiKeyConfigured,
                @NonNull String model,
                @Nullable String errorMessage
        ) {
            this.reachable = reachable;
            this.apiKeyConfigured = apiKeyConfigured;
            this.model = model;
            this.errorMessage = errorMessage;
        }
    }

    public interface Callback {
        void onSuccess(@NonNull AiAssistantResponse response);
        void onError(@NonNull ErrorType errorType, @Nullable String detail);
    }

    public interface HealthCallback {
        void onResult(@NonNull HealthStatus status);
    }

    public interface RequestHandle {
        void cancel();
    }

    private static final int CONNECT_TIMEOUT_MS = 10_000;
    private static final int READ_TIMEOUT_MS = 22_000;

    private final Context appContext;
    private final SecurePreferences securePreferences;
    private final AppExecutors executors;

    public GeminiProxyClient(@NonNull Context context) {
        this.appContext = context.getApplicationContext();
        this.securePreferences = new SecurePreferences(appContext);
        this.executors = AppExecutors.getInstance();
    }

    @Nullable
    public String getEffectiveProxyUrl() {
        String override = securePreferences.getAiProxyUrlOverride();
        if (override != null && !override.isEmpty()) {
            return override;
        }
        String buildUrl = BuildConfig.AI_PROXY_URL;
        if (buildUrl != null && !buildUrl.trim().isEmpty()) {
            return buildUrl.trim();
        }
        return null;
    }

    public boolean isProxyConfigured() {
        return getEffectiveProxyUrl() != null;
    }

    /**
     * Validates proxy endpoint URL: HTTPS required for any non-local host.
     */
    public static boolean isAllowedEndpointUrl(@Nullable String url) {
        if (url == null || url.trim().isEmpty()) {
            return false;
        }
        try {
            URI uri = URI.create(url.trim());
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (scheme == null || host == null) {
                return false;
            }
            if ("https".equalsIgnoreCase(scheme)) {
                return true;
            }
            if ("http".equalsIgnoreCase(scheme)) {
                String lowerHost = host.toLowerCase(Locale.ROOT);
                return "localhost".equals(lowerHost)
                        || "127.0.0.1".equals(lowerHost)
                        || "10.0.2.2".equals(lowerHost);
            }
            return false;
        } catch (IllegalArgumentException e) {
            return false;
        }
    }

    /**
     * Normalizes either a base host URL (https://proxy.example.com) or full endpoint
     * (https://proxy.example.com/chat or /api/assistant) to the chat endpoint URL.
     */
    @NonNull
    public static String resolveChatEndpoint(@NonNull String configuredUrl) {
        String trimmed = configuredUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.endsWith("/chat") || lower.endsWith("/api/assistant")) {
            return trimmed;
        }
        if (lower.endsWith("/health")) {
            return trimmed.substring(0, trimmed.length() - "/health".length()) + "/chat";
        }
        return trimmed + "/chat";
    }

    /**
     * Resolves the backend /health endpoint from any configured base or /chat URL.
     */
    @NonNull
    public static String resolveHealthEndpoint(@NonNull String configuredUrl) {
        String trimmed = configuredUrl.trim();
        while (trimmed.endsWith("/")) {
            trimmed = trimmed.substring(0, trimmed.length() - 1);
        }
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.endsWith("/health")) {
            return trimmed;
        }
        if (lower.endsWith("/chat")) {
            return trimmed.substring(0, trimmed.length() - "/chat".length()) + "/health";
        }
        if (lower.endsWith("/api/assistant")) {
            return trimmed.substring(0, trimmed.length() - "/api/assistant".length()) + "/health";
        }
        return trimmed + "/health";
    }

    public void checkHealth(@NonNull String configuredUrl, @NonNull HealthCallback callback) {
        if (!isAllowedEndpointUrl(configuredUrl)) {
            executors.runOnMainThread(() ->
                    callback.onResult(new HealthStatus(false, false, "", "Invalid or non-HTTPS URL")));
            return;
        }
        executors.networkIO().execute(() -> {
            HealthStatus status = checkHealthSync(configuredUrl, CONNECT_TIMEOUT_MS, 10_000);
            executors.runOnMainThread(() -> callback.onResult(status));
        });
    }

    @NonNull
    public static HealthStatus checkHealthSync(
            @NonNull String configuredUrl,
            int connectTimeoutMs,
            int readTimeoutMs
    ) {
        if (!isAllowedEndpointUrl(configuredUrl)) {
            return new HealthStatus(false, false, "", "Invalid or insecure URL");
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL(resolveHealthEndpoint(configuredUrl));
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(connectTimeoutMs);
            conn.setReadTimeout(readTimeoutMs);
            conn.setRequestProperty("Accept", "application/json");

            int code = conn.getResponseCode();
            String body = readStream(code >= 200 && code < 300 ? conn.getInputStream() : conn.getErrorStream());
            if (code >= 200 && code < 300) {
                JsonElement elem = JsonParser.parseString(body);
                if (elem.isJsonObject()) {
                    JsonObject obj = elem.getAsJsonObject();
                    boolean keyConfigured = obj.has("apiKeyConfigured")
                            && obj.get("apiKeyConfigured").getAsBoolean();
                    String model = obj.has("model") ? obj.get("model").getAsString() : "";
                    return new HealthStatus(true, keyConfigured, model, null);
                }
                return new HealthStatus(true, false, "", null);
            }
            return new HealthStatus(false, false, "", "HTTP " + code);
        } catch (Exception e) {
            return new HealthStatus(false, false, "", e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    @NonNull
    public RequestHandle sendTurn(
            @NonNull String userMessage,
            @NonNull String languageCode,
            @NonNull UserRole userRole,
            @NonNull List<AiTurn> history,
            @NonNull Callback callback
    ) {
        AtomicBoolean cancelled = new AtomicBoolean(false);
        RequestHandle handle = () -> cancelled.set(true);

        String endpoint = getEffectiveProxyUrl();
        if (endpoint == null) {
            executors.runOnMainThread(() -> callback.onError(ErrorType.NOT_CONFIGURED, null));
            return handle;
        }
        if (!isAllowedEndpointUrl(endpoint)) {
            executors.runOnMainThread(() -> callback.onError(ErrorType.INSECURE_URL, endpoint));
            return handle;
        }

        fetchIdTokenThenExecute(endpoint, userMessage, languageCode, userRole, history, cancelled, callback);
        return handle;
    }

    private void fetchIdTokenThenExecute(
            String endpoint,
            String userMessage,
            String languageCode,
            UserRole userRole,
            List<AiTurn> history,
            AtomicBoolean cancelled,
            Callback callback
    ) {
        if (FirebaseStatusHelper.isConfigured(appContext)) {
            FirebaseUser user = FirebaseAuth.getInstance().getCurrentUser();
            if (user != null) {
                user.getIdToken(false)
                        .addOnSuccessListener(result -> dispatchAsync(
                                endpoint, result.getToken(), userMessage, languageCode, userRole, history, cancelled, callback))
                        .addOnFailureListener(e -> dispatchAsync(
                                endpoint, null, userMessage, languageCode, userRole, history, cancelled, callback));
                return;
            }
        }
        dispatchAsync(endpoint, null, userMessage, languageCode, userRole, history, cancelled, callback);
    }

    private void dispatchAsync(
            String endpoint,
            @Nullable String firebaseIdToken,
            String userMessage,
            String languageCode,
            UserRole userRole,
            List<AiTurn> history,
            AtomicBoolean cancelled,
            Callback callback
    ) {
        executors.networkIO().execute(() -> {
            if (cancelled.get()) {
                return;
            }
            ChatCallOutcome outcome = executeChatRequestSync(
                    endpoint,
                    firebaseIdToken,
                    userMessage,
                    languageCode,
                    userRole,
                    history,
                    CONNECT_TIMEOUT_MS,
                    READ_TIMEOUT_MS
            );
            if (cancelled.get()) {
                return;
            }
            if (outcome.response != null) {
                executors.runOnMainThread(() -> callback.onSuccess(outcome.response));
            } else {
                ErrorType err = outcome.errorType != null ? outcome.errorType : ErrorType.SERVER_ERROR;
                executors.runOnMainThread(() -> callback.onError(err, outcome.errorDetail));
            }
        });
    }

    /**
     * Synchronous HTTP call usable directly in JVM mock-server integration tests.
     */
    @NonNull
    public static ChatCallOutcome executeChatRequestSync(
            @NonNull String configuredUrl,
            @Nullable String firebaseIdToken,
            @NonNull String userMessage,
            @NonNull String languageCode,
            @NonNull UserRole userRole,
            @NonNull List<AiTurn> history,
            int connectTimeoutMs,
            int readTimeoutMs
    ) {
        if (!isAllowedEndpointUrl(configuredUrl)) {
            return ChatCallOutcome.failure(ErrorType.INSECURE_URL, configuredUrl);
        }
        HttpURLConnection conn = null;
        try {
            URL url = new URL(resolveChatEndpoint(configuredUrl));
            conn = (HttpURLConnection) url.openConnection();
            conn.setRequestMethod("POST");
            conn.setConnectTimeout(connectTimeoutMs);
            conn.setReadTimeout(readTimeoutMs);
            conn.setDoOutput(true);
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8");
            conn.setRequestProperty("Accept", "application/json");
            if (firebaseIdToken != null && !firebaseIdToken.isEmpty()) {
                conn.setRequestProperty("Authorization", "Bearer " + firebaseIdToken);
            }

            String payload = buildRequestPayload(userMessage, languageCode, userRole, history);
            try (OutputStream os = conn.getOutputStream()) {
                os.write(payload.getBytes(StandardCharsets.UTF_8));
            }

            int status = conn.getResponseCode();
            InputStream stream = (status >= 200 && status < 300)
                    ? conn.getInputStream()
                    : conn.getErrorStream();
            String body = readStream(stream);

            if (status >= 200 && status < 300) {
                AiAssistantResponse parsed = AiResponseParser.parse(body);
                if (parsed != null) {
                    return ChatCallOutcome.success(parsed);
                }
                return ChatCallOutcome.failure(ErrorType.INVALID_RESPONSE, "Unreadable AI response");
            } else if (status == 401 || status == 403) {
                return ChatCallOutcome.failure(ErrorType.UNAUTHORIZED, "HTTP " + status);
            } else if (status == 429) {
                return ChatCallOutcome.failure(ErrorType.RATE_LIMITED, "HTTP 429");
            } else if (status == 503) {
                return ChatCallOutcome.failure(ErrorType.SERVICE_UNAVAILABLE, "HTTP 503");
            } else if (status == 504) {
                return ChatCallOutcome.failure(ErrorType.TIMEOUT, "HTTP 504");
            } else {
                return ChatCallOutcome.failure(ErrorType.SERVER_ERROR, "HTTP " + status);
            }
        } catch (SocketTimeoutException e) {
            return ChatCallOutcome.failure(ErrorType.TIMEOUT, e.getMessage());
        } catch (IOException e) {
            return ChatCallOutcome.failure(ErrorType.NETWORK_ERROR, e.getMessage());
        } finally {
            if (conn != null) {
                conn.disconnect();
            }
        }
    }

    @NonNull
    public static String buildRequestPayload(
            @NonNull String userMessage,
            @NonNull String languageCode,
            @NonNull UserRole userRole,
            @NonNull List<AiTurn> history
    ) {
        JsonObject root = new JsonObject();
        root.addProperty("message", userMessage);
        root.addProperty("language", languageCode);
        root.addProperty("userRole", userRole.getKey());

        JsonArray historyArray = new JsonArray();
        int start = Math.max(0, history.size() - 8);
        for (int i = start; i < history.size(); i++) {
            AiTurn turn = history.get(i);
            if (turn.role == AiTurn.Role.SYSTEM) {
                continue;
            }
            JsonObject turnObj = new JsonObject();
            turnObj.addProperty("role", turn.role == AiTurn.Role.USER ? "user" : "model");
            turnObj.addProperty("text", turn.text);
            historyArray.add(turnObj);
        }
        root.add("history", historyArray);
        return root.toString();
    }

    @NonNull
    private static String readStream(@Nullable InputStream stream) throws IOException {
        if (stream == null) {
            return "";
        }
        StringBuilder sb = new StringBuilder();
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(stream, StandardCharsets.UTF_8))) {
            String line;
            while ((line = reader.readLine()) != null) {
                sb.append(line).append('\n');
            }
        }
        return sb.toString().trim();
    }
}
