/*
 * Copyright (c) Ivan Pekov 2026
 * Copyright (c) Contributors 2026
 *
 * Permission is hereby granted, free of charge, to any person obtaining a copy
 * of this software and associated documentation files (the "Software"), to deal
 * in the Software without restriction, including without limitation the rights
 * to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the Software is
 * furnished to do so, subject to the following conditions:
 *
 * The above copyright notice and this permission notice shall be included in all
 * copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
 * IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
 * FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
 * AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
 * LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
 * OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE SOFTWARE.
 */
package com.mrivanplays.webmessenger.core.web;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mrivanplays.events.ResultedEvent;
import com.mrivanplays.events.reflection.Subscribe;
import com.mrivanplays.events.reflection.SubscribedEventListenerBakery;
import com.mrivanplays.webmessenger.api.Identifier;
import com.mrivanplays.webmessenger.api.Platform;
import com.mrivanplays.webmessenger.api.WebMessengerServer;
import com.mrivanplays.webmessenger.api.event.CustomRequestRegisterEvent;
import com.mrivanplays.webmessenger.api.event.HttpRequestHandleEvent;
import com.mrivanplays.webmessenger.api.event.WMSubscriptionEventListener;
import com.mrivanplays.webmessenger.api.ratelimit.RateLimiter;
import com.mrivanplays.webmessenger.api.ratelimit.SimpleRateLimiter;
import com.mrivanplays.webmessenger.api.request.CustomRequest;
import com.mrivanplays.webmessenger.api.request.RequestMetadata;
import com.mrivanplays.webmessenger.core.PlayerInfo;
import com.mrivanplays.webmessenger.core.ServerDataProvider;
import com.mrivanplays.webmessenger.core.ServerInfo;
import com.mrivanplays.webmessenger.core.ServerPing;
import com.mrivanplays.webmessenger.core.WebMessengerPlugin;
import com.mrivanplays.webmessenger.core.log.PluginLogger;
import com.mrivanplays.webmessenger.core.util.Either;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class WebServerIntegrationTest {

    private static final String SECRET = "integration-test-secret-0123456789";
    private static final Identifier ID = new Identifier("test", "plugin");

    @TempDir
    Path dataDirectory;

    private final ExecutorService executor = Executors.newCachedThreadPool();
    private final HttpClient client =
            HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private WebMessengerPlugin plugin;
    // captures log output, so expected errors are asserted on instead of printed as stack traces
    private final RecordingLogger logger = new RecordingLogger();

    @BeforeEach
    void writeConfig() throws IOException {
        Files.writeString(dataDirectory.resolve("config.yml"), """
            port: 0
            bind-address: 127.0.0.1
            secret: %s
            """.formatted(SECRET));
    }

    @AfterEach
    void stop() {
        if (plugin != null) {
            plugin.disable();
        }
        executor.shutdownNow();
    }

    private WebMessengerPlugin newPlugin() {
        WebMessengerPlugin created = new WebMessengerPlugin(logger, dataDirectory, "test");
        created.setDataProvider(new StubProvider());
        created.setAsyncExecutor(executor);
        return created;
    }

    private void start() {
        plugin = newPlugin();
        plugin.enable();
    }

    private WebServerBootstrap server() {
        return plugin.getWebServer();
    }

    private HttpResponse<String> send(String method, String path, String body, boolean auth) throws Exception {
        var address = server().address();
        assertNotNull(address, "server did not start");
        var builder = HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + address.getPort() + path))
                .timeout(Duration.ofSeconds(5))
                .method(
                        method,
                        body == null
                                ? HttpRequest.BodyPublishers.noBody()
                                : HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8));
        if (auth) {
            builder.header("X-secret", SECRET);
        }
        return client.send(builder.build(), HttpResponse.BodyHandlers.ofString());
    }

    private HttpResponse<String> get(String path) throws Exception {
        return send("GET", path, null, true);
    }

    private HttpResponse<String> post(String path, String body) throws Exception {
        return send("POST", path, body, true);
    }

    private static CustomRequest hello(String route) {
        return CustomRequest.functional(RequestMetadata.simpleGet(ID, route), ctx -> {
            ctx.setResponseCode(200);
            JsonObject o = new JsonObject();
            o.addProperty("hello", "world");
            ctx.writeResponse(o);
        });
    }

    private void listen(Object listener) {
        SubscribedEventListenerBakery.registerListeners(server().eventBus(), (WMSubscriptionEventListener) listener);
    }

    @Test
    void authentication() throws Exception {
        start();
        assertEquals(403, send("GET", "/playerInfo?name=Bob", null, false).statusCode());
        var wrong = HttpRequest.newBuilder(
                        URI.create("http://127.0.0.1:" + server().address().getPort() + "/playerInfo?name=Bob"))
                .header("X-secret", SECRET + "x")
                .build();
        assertEquals(
                403, client.send(wrong, HttpResponse.BodyHandlers.ofString()).statusCode());
        assertEquals(200, get("/playerInfo?name=Bob").statusCode());
        // unauthenticated endpoint
        assertEquals(200, send("GET", "/robots.txt", null, false).statusCode());
    }

    @Test
    void routesAreMatchedExactly() throws Exception {
        start();
        assertEquals(404, get("/playerInfoXYZ?name=Bob").statusCode());
        assertEquals(404, get("/playerInfo/extra?name=Bob").statusCode());
        assertEquals(200, get("/playerInfo/?name=Bob").statusCode());
        assertEquals(404, get("/nothing").statusCode());
    }

    @Test
    void badInputGets4xx() throws Exception {
        start();
        assertEquals(400, get("/playerInfo").statusCode());
        assertEquals(400, get("/playerInfo?name=").statusCode());
        assertEquals(400, get("/playerInfo?uuid=nope").statusCode());
        assertEquals(400, get("/retrieveCookie?name=Bob&cookieId=a:b:c").statusCode());
        assertEquals(405, get("/executeCommand").statusCode());
        assertEquals(400, post("/executeCommand", null).statusCode());
        assertEquals(400, post("/executeCommand", "{not json").statusCode());
        assertEquals(400, post("/executeCommand", "[1]").statusCode());
        assertEquals(400, post("/executeCommand", "{\"command\":{}}").statusCode());
        assertEquals(400, post("/storeCookie", "{\"cookieId\":1}").statusCode());
    }

    @Test
    void commandResults() throws Exception {
        start();
        assertEquals(200, post("/executeCommand", "{\"command\":\"say hi\"}").statusCode());
        assertEquals(502, post("/executeCommand", "{\"command\":\"unknown\"}").statusCode());
        // used to never answer
        assertEquals(500, post("/executeCommand", "{\"command\":\"explode\"}").statusCode());
        assertTrue(
                logger.hasError("Exception during handling of request '/executeCommand'", IllegalStateException.class));
    }

    @Test
    void serverInfoListsOnlyThatServersPlayers() throws Exception {
        start();
        var response = get("/serverInfo?serverName=lobby");
        assertEquals(200, response.statusCode());
        var players = JsonParser.parseString(response.body())
                .getAsJsonObject()
                .getAsJsonObject("response")
                .getAsJsonArray("players");
        assertEquals(1, players.size());
        assertEquals("Bob", players.get(0).getAsJsonObject().get("name").getAsString());
    }

    @Test
    void customRouteRegisteredBeforeBootIsServed() throws Exception {
        start();
        // register while the HTTP server is not running; boot() must mount it
        server().shutdown();
        server().customRequestRegistrar().registerRequest(hello("/early"));
        server().boot();
        waitFor(() -> get("/early").statusCode() == 200);
        assertTrue(get("/availableRequests").body().contains("/early"));
    }

    @Test
    void customRouteLifecycle() throws Exception {
        start();
        var registrar = server().customRequestRegistrar();
        assertThrows(IllegalArgumentException.class, () -> registrar.registerRequest(hello("/playerInfo")));

        CustomRequest request = hello("/custom");
        registrar.registerRequest(request);
        waitFor(() -> get("/custom").statusCode() == 200);
        assertEquals(404, get("/customX").statusCode());

        registrar.unregisterRequest(request.metadata());
        assertEquals(404, get("/custom").statusCode());
        assertFalse(get("/availableRequests").body().contains("/custom"));
        assertTrue(registrar.isRouteAvailable("/custom"));
    }

    @Test
    void cancelledRegistrationFreesRoute() throws Exception {
        start();
        listen(new CancelRegistrations());
        var registrar = server().customRequestRegistrar();
        registrar.registerRequest(hello("/cancelled"));
        waitFor(() -> registrar.isRouteAvailable("/cancelled"));
        assertEquals(404, get("/cancelled").statusCode());
    }

    @Test
    void deniedRequestIsAnswered() throws Exception {
        start();
        listen(new DenyRequests());
        assertEquals(403, get("/playerInfo?name=Bob").statusCode());
    }

    @Test
    void rateLimitAppliesToCustomRoutes() throws Exception {
        start();
        server().customRequestRegistrar().registerRequest(hello("/limited"));
        waitFor(() -> get("/limited").statusCode() == 200);
        server().setRateLimiter(SimpleRateLimiter.of(RateLimiter.Settings.of(Duration.ofMinutes(1), 2)));
        assertEquals(200, get("/limited").statusCode());
        assertEquals(200, get("/limited").statusCode());
        assertEquals(429, get("/limited").statusCode());
        assertEquals(429, get("/playerInfo?name=Bob").statusCode());
    }

    @Test
    void generatesSecretAndSurvivesReload() throws Exception {
        Files.writeString(dataDirectory.resolve("config.yml"), "port: 0\nbind-address: 127.0.0.1\nsecret: ''\n");
        start();
        String generated = plugin.getConfig().getSecret();
        assertTrue(generated.length() >= 40, generated);
        assertTrue(Files.readString(dataDirectory.resolve("config.yml")).contains(generated));

        plugin.disable();
        plugin = newPlugin();
        plugin.enable();
        assertEquals(generated, plugin.getConfig().getSecret());
        assertEquals(plugin.getWebServer(), WebMessengerServer.getInstance());
    }

    @Test
    void legacyDefaultSecretIsReplaced() throws Exception {
        Files.writeString(
                dataDirectory.resolve("config.yml"), "port: 0\nbind-address: 127.0.0.1\nsecret: 43ab005peek2ehrje\n");
        start();
        assertNotEquals("43ab005peek2ehrje", plugin.getConfig().getSecret());
    }

    @Test
    void servesHttpsWithKeystore() throws Exception {
        String keytool =
                Path.of(System.getProperty("java.home"), "bin", "keytool").toString();
        Process process = new ProcessBuilder(
                        keytool,
                        "-genkeypair",
                        "-keystore",
                        dataDirectory.resolve("tls.p12").toString(),
                        "-storetype",
                        "PKCS12",
                        "-storepass",
                        "changeit",
                        "-keypass",
                        "changeit",
                        "-alias",
                        "webmessenger",
                        "-keyalg",
                        "RSA",
                        "-keysize",
                        "2048",
                        "-dname",
                        "CN=localhost",
                        "-ext",
                        "san=ip:127.0.0.1",
                        "-validity",
                        "1")
                .redirectErrorStream(true)
                .start();
        assertEquals(0, process.waitFor(), new String(process.getInputStream().readAllBytes()));
        Files.writeString(dataDirectory.resolve("config.yml"), """
            port: 0
            bind-address: 127.0.0.1
            secret: %s
            tls-keystore: tls.p12
            tls-keystore-password: changeit
            """.formatted(SECRET));
        start();

        var trustAll = javax.net.ssl.SSLContext.getInstance("TLS");
        trustAll.init(
                null,
                new javax.net.ssl.TrustManager[] {
                    new javax.net.ssl.X509TrustManager() {
                        @Override
                        public void checkClientTrusted(java.security.cert.X509Certificate[] chain, String authType) {}

                        @Override
                        public void checkServerTrusted(java.security.cert.X509Certificate[] chain, String authType) {}

                        @Override
                        public java.security.cert.X509Certificate[] getAcceptedIssuers() {
                            return new java.security.cert.X509Certificate[0];
                        }
                    }
                },
                null);
        var params = new javax.net.ssl.SSLParameters();
        params.setEndpointIdentificationAlgorithm(null);
        HttpClient https = HttpClient.newBuilder()
                .sslContext(trustAll)
                .sslParameters(params)
                .build();
        var request = HttpRequest.newBuilder(
                        URI.create("https://127.0.0.1:" + server().address().getPort() + "/playerInfo?name=Bob"))
                .header("X-secret", SECRET)
                .build();
        assertEquals(
                200, https.send(request, HttpResponse.BodyHandlers.ofString()).statusCode());
    }

    @Test
    void missingKeystoreDoesNotFallBackToHttp() throws Exception {
        Files.writeString(
                dataDirectory.resolve("config.yml"),
                "port: 0\nbind-address: 127.0.0.1\nsecret: " + SECRET + "\ntls-keystore: missing.p12\n");
        start();
        assertEquals(null, server().address());
        assertTrue(logger.hasError("Couldn't start server", IOException.class));
    }

    interface Check {
        boolean ok() throws Exception;
    }

    private static void waitFor(Check check) throws Exception {
        long deadline = System.nanoTime() + Duration.ofSeconds(5).toNanos();
        while (!check.ok()) {
            if (System.nanoTime() > deadline) {
                throw new AssertionError("condition not met within 5s");
            }
            Thread.sleep(20);
        }
    }

    public static class CancelRegistrations implements WMSubscriptionEventListener {
        @Override
        public Identifier webMessengerIdentifier() {
            return ID;
        }

        @Subscribe
        public void onRegister(CustomRequestRegisterEvent event) {
            event.setResult(ResultedEvent.GenericResult.DENIED);
        }
    }

    public static class DenyRequests implements WMSubscriptionEventListener {
        @Override
        public Identifier webMessengerIdentifier() {
            return ID;
        }

        @Subscribe
        public void onHandle(HttpRequestHandleEvent event) {
            event.setResult(ResultedEvent.GenericResult.DENIED);
        }
    }

    static class StubProvider implements ServerDataProvider {

        private final ServerInfo lobby = new ServerInfo() {
            @Override
            public int onlinePlayers() {
                return 1;
            }

            @Override
            public Collection<PlayerInfo> connectedPlayers() {
                return List.of(new PlayerInfo("Bob", UUID.randomUUID(), this));
            }

            @Override
            public String name() {
                return "lobby";
            }

            @Override
            public CompletableFuture<ServerPing> ping() {
                return CompletableFuture.completedFuture(new ServerPing("1", true, "motd"));
            }
        };

        @Override
        public PlayerInfo playerInfo(String name) {
            return new PlayerInfo(name, UUID.randomUUID(), lobby);
        }

        @Override
        public PlayerInfo playerInfo(UUID uuid) {
            return null;
        }

        @Override
        public CompletableFuture<Boolean> performCommand(String command) {
            return switch (command) {
                case "explode" -> CompletableFuture.failedFuture(new IllegalStateException("boom"));
                case "unknown" -> CompletableFuture.completedFuture(false);
                default -> CompletableFuture.completedFuture(true);
            };
        }

        @Override
        public ServerInfo serverInfo(String serverName) {
            return serverName.equals("lobby") ? lobby : null;
        }

        @Override
        public Platform type() {
            return Platform.VELOCITY;
        }

        @Override
        public CompletableFuture<byte[]> retrieveCookieFor(Either<String, UUID> info, String cookie) {
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public boolean storeCookie(Either<String, UUID> info, String cookie, byte[] data) {
            return true;
        }

        @Override
        public int onlinePlayers() {
            return 2;
        }

        @Override
        public Collection<PlayerInfo> connectedPlayers() {
            return List.of(
                    new PlayerInfo("Bob", UUID.randomUUID(), lobby), new PlayerInfo("Alice", UUID.randomUUID(), null));
        }

        @Override
        public String name() {
            return "proxy";
        }

        @Override
        public CompletableFuture<ServerPing> ping() {
            return CompletableFuture.completedFuture(new ServerPing("1", true, "motd"));
        }
    }

    static class RecordingLogger implements PluginLogger {

        record Error(String message, Throwable error) {}

        final List<Error> errors = new CopyOnWriteArrayList<>();

        boolean hasError(String messagePrefix, Class<? extends Throwable> type) {
            return errors.stream().anyMatch(e -> e.message().startsWith(messagePrefix) && type.isInstance(e.error()));
        }

        @Override
        public void info(String message) {}

        @Override
        public void warn(String message) {}

        @Override
        public void error(String message, Throwable e) {
            errors.add(new Error(message, e));
        }

        @Override
        public void debug(String message) {}

        @Override
        public void enableDebugMessages() {}
    }
}
