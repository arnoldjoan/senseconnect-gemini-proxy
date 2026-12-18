package com.senseconnect.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import com.senseconnect.app.core.ai.AiTurn;
import com.senseconnect.app.core.ai.AssistantAction;
import com.senseconnect.app.core.ai.GeminiProxyClient;
import com.senseconnect.app.core.security.UserRole;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Real mock-HTTP integration tests exercising GeminiProxyClient over a local
 * TCP ServerSocket HTTP server (verifying URL normalization, Bearer header,
 * JSON request/response contract, /health check, 429 quota, 503 missing key,
 * 401 auth, invalid JSON, and read timeouts).
 */
public class GeminiProxyClientMockHttpTest {

    private ServerSocket serverSocket;
    private ExecutorService serverExecutor;
    private final AtomicBoolean running = new AtomicBoolean(false);
    private String baseUrl;

    private final AtomicInteger nextStatus = new AtomicInteger(200);
    private final AtomicReference<String> nextBody = new AtomicReference<>("");
    private final AtomicReference<String> lastPath = new AtomicReference<>("");
    private final AtomicReference<String> lastAuthHeader = new AtomicReference<>("");
    private final AtomicReference<String> lastRequestBody = new AtomicReference<>("");
    private final AtomicInteger delayMs = new AtomicInteger(0);

    @Before
    public void setUp() throws IOException {
        serverSocket = new ServerSocket(0, 10, InetAddress.getByName("127.0.0.1"));
        baseUrl = "http://127.0.0.1:" + serverSocket.getLocalPort();
        running.set(true);
        serverExecutor = Executors.newCachedThreadPool();
        serverExecutor.execute(this::acceptLoop);
    }

    @After
    public void tearDown() throws IOException {
        running.set(false);
        if (serverSocket != null && !serverSocket.isClosed()) {
            serverSocket.close();
        }
        if (serverExecutor != null) {
            serverExecutor.shutdownNow();
        }
    }

    private void acceptLoop() {
        while (running.get()) {
            try {
                Socket client = serverSocket.accept();
                serverExecutor.execute(() -> handleClient(client));
            } catch (IOException ignored) {
                break;
            }
        }
    }

    private void handleClient(Socket socket) {
        try (Socket s = socket) {
            BufferedReader reader = new BufferedReader(
                    new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
            String requestLine = reader.readLine();
            if (requestLine == null) {
                return;
            }
            String[] parts = requestLine.split(" ");
            if (parts.length >= 2) {
                lastPath.set(parts[1]);
            }

            int contentLength = 0;
            String auth = "";
            String line;
            while ((line = reader.readLine()) != null && !line.isEmpty()) {
                String lower = line.toLowerCase(Locale.ROOT);
                if (lower.startsWith("content-length:")) {
                    contentLength = Integer.parseInt(line.substring(15).trim());
                } else if (lower.startsWith("authorization:")) {
                    auth = line.substring(14).trim();
                }
            }
            lastAuthHeader.set(auth);

            if (contentLength > 0) {
                char[] buf = new char[contentLength];
                int read = 0;
                while (read < contentLength) {
                    int n = reader.read(buf, read, contentLength - read);
                    if (n < 0) {
                        break;
                    }
                    read += n;
                }
                lastRequestBody.set(new String(buf, 0, read));
            } else {
                lastRequestBody.set("");
            }

            int sleep = delayMs.get();
            if (sleep > 0) {
                Thread.sleep(sleep);
            }

            byte[] bodyBytes = nextBody.get().getBytes(StandardCharsets.UTF_8);
            int status = nextStatus.get();
            String header = "HTTP/1.1 " + status + " OK\r\n"
                    + "Content-Type: application/json; charset=utf-8\r\n"
                    + "Content-Length: " + bodyBytes.length + "\r\n"
                    + "Connection: close\r\n\r\n";

            OutputStream os = s.getOutputStream();
            os.write(header.getBytes(StandardCharsets.UTF_8));
            os.write(bodyBytes);
            os.flush();
        } catch (Exception ignored) {
        }
    }

    @Test
    public void normalizesBaseAndFullProxyUrlsToChatAndHealth() {
        assertEquals("https://proxy.example.com/chat",
                GeminiProxyClient.resolveChatEndpoint("https://proxy.example.com"));
        assertEquals("https://proxy.example.com/chat",
                GeminiProxyClient.resolveChatEndpoint("https://proxy.example.com/"));
        assertEquals("https://proxy.example.com/chat",
                GeminiProxyClient.resolveChatEndpoint("https://proxy.example.com/chat"));
        assertEquals("https://proxy.example.com/health",
                GeminiProxyClient.resolveHealthEndpoint("https://proxy.example.com/chat"));
        assertEquals("https://proxy.example.com/health",
                GeminiProxyClient.resolveHealthEndpoint("https://proxy.example.com"));
    }

    @Test
    public void healthCheckDetectsConfiguredAndDegradedServer() {
        nextStatus.set(200);
        nextBody.set("{\"status\":\"ok\",\"model\":\"gemini-2.5-flash\",\"apiKeyConfigured\":true}");
        GeminiProxyClient.HealthStatus ok = GeminiProxyClient.checkHealthSync(baseUrl, 2000, 2000);
        assertTrue(ok.reachable);
        assertTrue(ok.apiKeyConfigured);
        assertEquals("gemini-2.5-flash", ok.model);
        assertEquals("/health", lastPath.get());

        nextBody.set("{\"status\":\"degraded\",\"model\":\"gemini-2.5-flash\",\"apiKeyConfigured\":false}");
        GeminiProxyClient.HealthStatus degraded = GeminiProxyClient.checkHealthSync(baseUrl + "/chat", 2000, 2000);
        assertTrue(degraded.reachable);
        assertFalse(degraded.apiKeyConfigured);
        assertEquals("/health", lastPath.get());
    }

    @Test
    public void chatRequestSendsTokenAndParsesStructuredAction() {
        nextStatus.set(200);
        nextBody.set("{\"spokenResponse\":\"Opening Obstacle Navigation.\",\"action\":\"OPEN_OBSTACLE\",\"parameters\":{},\"requiresConfirmation\":false,\"needsClarification\":false}");

        GeminiProxyClient.ChatCallOutcome outcome = GeminiProxyClient.executeChatRequestSync(
                baseUrl,
                "mock-firebase-jwt",
                "Open Obstacle Navigation",
                "te",
                UserRole.PRIMARY_USER,
                Collections.singletonList(new AiTurn(AiTurn.Role.USER, "Hello", 1L)),
                3000,
                3000
        );

        assertNotNull(outcome.response);
        assertNull(outcome.errorType);
        assertEquals(AssistantAction.OPEN_OBSTACLE, outcome.response.action);
        assertEquals("/chat", lastPath.get());
        assertEquals("Bearer mock-firebase-jwt", lastAuthHeader.get());
        assertTrue(lastRequestBody.get().contains("Open Obstacle Navigation"));
        assertTrue(lastRequestBody.get().contains("\"language\":\"te\""));
    }

    @Test
    public void mapsHttp429QuotaAnd503And401AndInvalidJsonCleanly() {
        nextStatus.set(429);
        nextBody.set("{\"detail\":\"Quota exceeded\"}");
        assertEquals(GeminiProxyClient.ErrorType.RATE_LIMITED,
                GeminiProxyClient.executeChatRequestSync(baseUrl, null, "Hi", "en", UserRole.PRIMARY_USER, Collections.emptyList(), 2000, 2000).errorType);

        nextStatus.set(503);
        nextBody.set("{\"detail\":\"Key missing\"}");
        assertEquals(GeminiProxyClient.ErrorType.SERVICE_UNAVAILABLE,
                GeminiProxyClient.executeChatRequestSync(baseUrl, null, "Hi", "en", UserRole.PRIMARY_USER, Collections.emptyList(), 2000, 2000).errorType);

        nextStatus.set(401);
        nextBody.set("{\"detail\":\"Unauthorized\"}");
        assertEquals(GeminiProxyClient.ErrorType.UNAUTHORIZED,
                GeminiProxyClient.executeChatRequestSync(baseUrl, null, "Hi", "en", UserRole.PRIMARY_USER, Collections.emptyList(), 2000, 2000).errorType);

        nextStatus.set(200);
        nextBody.set("not-json");
        assertEquals(GeminiProxyClient.ErrorType.INVALID_RESPONSE,
                GeminiProxyClient.executeChatRequestSync(baseUrl, null, "Hi", "en", UserRole.PRIMARY_USER, Collections.emptyList(), 2000, 2000).errorType);
    }

    @Test
    public void handlesSocketReadTimeoutGracefully() {
        nextStatus.set(200);
        nextBody.set("{\"spokenResponse\":\"Late\",\"action\":\"NONE\"}");
        delayMs.set(350);

        GeminiProxyClient.ChatCallOutcome outcome = GeminiProxyClient.executeChatRequestSync(
                baseUrl, null, "Hi", "en", UserRole.PRIMARY_USER, Collections.emptyList(), 1000, 70);
        assertEquals(GeminiProxyClient.ErrorType.TIMEOUT, outcome.errorType);
        delayMs.set(0);
    }

    @Test
    public void rejectsInsecureRemoteHttpBeforeConnecting() {
        GeminiProxyClient.ChatCallOutcome outcome = GeminiProxyClient.executeChatRequestSync(
                "http://public-unencrypted.example.com/chat",
                null,
                "Hi",
                "en",
                UserRole.PRIMARY_USER,
                Collections.emptyList(),
                1000,
                1000
        );
        assertEquals(GeminiProxyClient.ErrorType.INSECURE_URL, outcome.errorType);
    }
}
