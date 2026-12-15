package com.sk.launcher.auth;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.awt.Desktop;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * Microsoft OAuth + Xbox Live + Minecraft services auth flow with PKCE.
 *
 * Requirements to use this:
 *   1. Register an Azure app at https://portal.azure.com (type: Web, "Mobile
 *      and desktop applications" redirect URI http://localhost:PORT, no client
 *      secret needed because we use PKCE).
 *   2. Put the Application (client) ID in {@code ~/.sk-launch/config.json}.
 *   3. Configure the same redirect URI on the Azure app.
 *
 * The result is a {@link McProfile} + a Minecraft access token, both of which
 * you should persist to disk so the player doesn't have to re-login every time.
 */
public final class MicrosoftAuth {

    private static final String AUTH_URL  = "https://login.microsoftonline.com/consumers/oauth2/v2.0/authorize";
    private static final String TOKEN_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token";
    private static final String XBL_URL   = "https://user.auth.xboxlive.com/user/authenticate";
    private static final String XSTS_URL  = "https://xsts.auth.xboxlive.com/xsts/authorize";
    private static final String MC_LOGIN  = "https://api.minecraftservices.com/authentication/login_with_xbox";
    private static final String MC_PROF   = "https://api.minecraftservices.com/minecraft/profile";

    private static final String SCOPE = "XboxLive.signin offline_access";
    private static final String REDIRECT_HOST = "localhost";
    private static final int    REDIRECT_PORT = 8731;

    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(15))
            .build();

    private static final ObjectMapper MAPPER = new ObjectMapper();

    private MicrosoftAuth() {}

    /**
     * Runs the full login flow. Opens a browser, captures the redirect,
     * exchanges tokens through XBL -> XSTS -> Minecraft.
     *
     * @param azureClientId your Azure app's client id
     * @return the authenticated Minecraft profile + tokens
     * @throws IOException on any network / parse failure
     */
    public static McProfile login(String azureClientId) throws IOException {
        if (azureClientId == null || azureClientId.isBlank()) {
            throw new IOException("Azure client id is not configured. Edit ~/.sk-launch/config.json.");
        }

        // PKCE pair
        String verifier  = randomString(64);
        String challenge = base64UrlNoPad(sha256(verifier));

        String redirectUri = "http://" + REDIRECT_HOST + ":" + REDIRECT_PORT;
        String state = randomString(16);

        // Start local HTTP server that captures the auth code.
        CountDownLatch latch = new CountDownLatch(1);
        AtomicReference<String> codeRef = new AtomicReference<>();
        AtomicReference<String> errorRef = new AtomicReference<>();

        HttpServer server = HttpServer.create(new InetSocketAddress(REDIRECT_PORT), 0);
        server.createContext("/", ex -> {
            String q = ex.getRequestURI().getQuery();
            byte[] body;
            if (q == null) {
                body = "Missing query".getBytes(StandardCharsets.UTF_8);
            } else {
                String code = param(q, "code");
                String st   = param(q, "state");
                String err  = param(q, "error_description");
                String msg;
                if (err != null) {
                    errorRef.set(err);
                    msg = "Login failed: " + err + ". You can close this tab.";
                } else if (!state.equals(st)) {
                    errorRef.set("State mismatch");
                    msg = "State mismatch. You can close this tab.";
                } else if (code != null) {
                    codeRef.set(code);
                    msg = "<h2>Login complete</h2>You can close this tab and return to the launcher.";
                } else {
                    msg = "Unexpected response";
                }
                body = msg.getBytes(StandardCharsets.UTF_8);
            }
            ex.sendResponseHeaders(200, body.length);
            try (OutputStream os = ex.getResponseBody()) { os.write(body); }
            latch.countDown();
        });
        server.start();

        try {
            String url = AUTH_URL
                    + "?client_id=" + enc(azureClientId)
                    + "&response_type=code"
                    + "&redirect_uri=" + enc(redirectUri)
                    + "&response_mode=query"
                    + "&scope=" + enc(SCOPE)
                    + "&state=" + state
                    + "&code_challenge=" + challenge
                    + "&code_challenge_method=S256"
                    + "&prompt=select_account";

            if (Desktop.isDesktopSupported() && Desktop.getDesktop().isSupported(Desktop.Action.BROWSE)) {
                Desktop.getDesktop().browse(URI.create(url));
            } else {
                throw new IOException("Open this URL in your browser to log in:\n" + url);
            }

            if (!latch.await(5, TimeUnit.MINUTES)) {
                throw new IOException("Timed out waiting for login (5 minutes)");
            }
            if (errorRef.get() != null) {
                throw new IOException(errorRef.get());
            }
            String code = codeRef.get();
            if (code == null) throw new IOException("No auth code received");

            // 1) MS code -> MS tokens
            JsonNode ms = postForm(TOKEN_URL, Map.of(
                    "client_id", azureClientId,
                    "code", code,
                    "grant_type", "authorization_code",
                    "redirect_uri", redirectUri,
                    "code_verifier", verifier,
                    "scope", SCOPE));
            String msAccess  = ms.get("access_token").asText();
            String msRefresh = ms.has("refresh_token") ? ms.get("refresh_token").asText() : null;

            // 2) MS -> XBL
            String xblBody = "{\"Properties\":{\"AuthMethod\":\"RPC\","
                    + "\"SiteName\":\"user.auth.xboxlive.com\","
                    + "\"RpsTicket\":\"d=" + msAccess + "\"},"
                    + "\"RelyingParty\":\"http://xboxlive.com\",\"TokenType\":\"JWT\"}";
            JsonNode xbl = postJson(XBL_URL, xblBody);
            String xblToken = xbl.get("Token").asText();
            String userHash = xbl.get("DisplayClaims").get("xui").get(0).get("uhs").asText();

            // 3) XBL -> XSTS
            String xstsBody = "{\"Properties\":{\"UserTokens\":[\"" + xblToken + "\"],"
                    + "\"SandboxId\":\"RETAIL\"},"
                    + "\"RelyingParty\":\"rpc://api.minecraftservices.com/\",\"TokenType\":\"JWT\"}";
            JsonNode xsts = postJson(XSTS_URL, xstsBody);
            String xstsToken = xsts.get("Token").asText();

            // 4) XSTS -> MC
            String mcBody = "{\"identityToken\":\"XBL3.0 x=" + userHash + ";" + xstsToken + "\","
                    + "\"ensureLegacyEnabled\":true}";
            JsonNode mc = postJson(MC_LOGIN, mcBody);
            String mcToken = mc.get("access_token").asText();

            // 5) MC profile
            JsonNode prof = getJson(MC_PROF, mcToken);
            McProfile p = new McProfile();
            p.uuid           = prof.get("id").asText();
            p.username       = prof.get("name").asText();
            p.mcAccessToken  = mcToken;
            p.msRefreshToken = msRefresh;
            return p;

        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Login interrupted", e);
        } finally {
            server.stop(0);
        }
    }

    /** Persists the most recent successful login so the player isn't re-prompted. */
    public static void save(McProfile profile, java.nio.file.Path tokenFile) throws IOException {
        java.nio.file.Files.createDirectories(tokenFile.getParent());
        MAPPER.writerWithDefaultPrettyPrinter().writeValue(tokenFile.toFile(), profile);
    }

    public static McProfile loadSaved(java.nio.file.Path tokenFile) throws IOException {
        if (!java.nio.file.Files.exists(tokenFile)) return null;
        return MAPPER.readValue(tokenFile.toFile(), McProfile.class);
    }

    // --- HTTP helpers ---

    private static JsonNode postForm(String url, java.util.Map<String, String> form) throws IOException {
        String body = form.entrySet().stream()
                .map(e -> enc(e.getKey()) + "=" + enc(e.getValue()))
                .reduce((a, b) -> a + "&" + b).orElse("");
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
        try {
            HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            return parseOrThrow(r, url);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    private static JsonNode postJson(String url, String json) throws IOException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(json))
                .build();
        try {
            HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            return parseOrThrow(r, url);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    private static JsonNode getJson(String url, String bearer) throws IOException {
        HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                .header("Authorization", "Bearer " + bearer)
                .GET()
                .build();
        try {
            HttpResponse<String> r = HTTP.send(req, HttpResponse.BodyHandlers.ofString());
            return parseOrThrow(r, url);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException(e);
        }
    }

    private static JsonNode parseOrThrow(HttpResponse<String> r, String url) throws IOException {
        if (r.statusCode() / 100 != 2) {
            throw new IOException("HTTP " + r.statusCode() + " from " + url + ": " + r.body());
        }
        return MAPPER.readTree(r.body());
    }

    // --- crypto / encoding ---

    private static String randomString(int len) {
        byte[] b = new byte[len];
        new SecureRandom().nextBytes(b);
        return base64UrlNoPad(b);
    }

    private static byte[] sha256(String s) {
        try {
            return MessageDigest.getInstance("SHA-256").digest(s.getBytes(StandardCharsets.US_ASCII));
        } catch (Exception e) { throw new RuntimeException(e); }
    }

    private static String base64UrlNoPad(byte[] b) {
        return Base64.getUrlEncoder().withoutPadding().encodeToString(b);
    }

    private static String enc(String s) {
        return URLEncoder.encode(s, StandardCharsets.UTF_8);
    }

    private static String param(String query, String key) {
        for (String kv : query.split("&")) {
            int i = kv.indexOf('=');
            if (i > 0 && kv.substring(0, i).equals(key)) {
                return java.net.URLDecoder.decode(kv.substring(i + 1), StandardCharsets.UTF_8);
            }
        }
        return null;
    }
}
