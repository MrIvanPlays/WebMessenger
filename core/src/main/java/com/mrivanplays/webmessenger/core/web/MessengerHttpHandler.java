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

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.mrivanplays.webmessenger.api.event.HttpRequestHandleEvent;
import com.mrivanplays.webmessenger.api.ratelimit.RateLimiter;
import com.mrivanplays.webmessenger.api.request.RequestMetadata;
import com.mrivanplays.webmessenger.api.request.RequestType;
import com.mrivanplays.webmessenger.core.WebMessengerPlugin;
import com.mrivanplays.webmessenger.core.apiimpl.RequestResponseContextImpl;
import com.mrivanplays.webmessenger.core.util.TwoValue;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;

public abstract class MessengerHttpHandler implements HttpHandler {

    private static final String CLIENT_ADDRESS_ATTRIBUTE = "webmessenger.clientAddress";
    private static final int MAX_BODY_BYTES = 1024 * 1024;

    protected final Gson gson = new Gson();

    private final WebMessengerPlugin plugin;
    private final boolean shouldAuthenticate;

    public MessengerHttpHandler(WebMessengerPlugin plugin) {
        this(plugin, true);
    }

    public MessengerHttpHandler(WebMessengerPlugin plugin, boolean shouldAuthenticate) {
        this.plugin = plugin;
        this.shouldAuthenticate = shouldAuthenticate;
    }

    public abstract RequestMetadata metadata();

    /**
     * Handle the request. Implementations must send exactly one response, either before returning or
     * later from a callback. Throwing results in a 500 response.
     */
    protected abstract void handle0(HttpExchange exchange) throws IOException;

    @Override
    public void handle(HttpExchange exchange) {
        try {
            WebServerBootstrap server = plugin.getWebServer();
            if (server == null) {
                this.sendError(exchange, "Service Unavailable", 503);
                return;
            }
            InetSocketAddress client = ClientAddressResolver.resolve(
                    exchange.getRemoteAddress(),
                    exchange.getRequestHeaders().get("X-Forwarded-For"),
                    plugin.getTrustedProxies());
            exchange.setAttribute(CLIENT_ADDRESS_ATTRIBUTE, client);

            RateLimiter rateLimiter = server.rateLimiter().orElse(null);
            if (rateLimiter != null) {
                if (!rateLimiter.process(client)) {
                    this.sendError(exchange, "Too Many Requests", 429);
                    return;
                }
                exchange.getResponseHeaders()
                        .add("X-Ratelimit-Remaining", String.valueOf(rateLimiter.remainingRequests(client)));
                exchange.getResponseHeaders()
                        .add(
                                "X-Ratelimit-Limit",
                                String.valueOf(rateLimiter.settings().threshold()));
            }
            // HttpServer matches contexts by prefix; only serve the exact route (optionally with a
            // trailing slash) so that '/playerInfoXYZ' is not handled by '/playerInfo'
            if (!this.isExactPath(exchange)) {
                this.sendError(exchange, "Not Found", 404);
                return;
            }
            if (shouldAuthenticate && !this.isAuthenticated(exchange)) {
                this.sendError(exchange, "Forbidden", 403);
                return;
            }
            if ((this.metadata().type() != RequestType.ALL)
                    && !exchange.getRequestMethod()
                            .equalsIgnoreCase(this.metadata().type().name())) {
                this.sendError(
                        exchange,
                        "Expected " + this.metadata().type().name() + ", got " + exchange.getRequestMethod(),
                        405);
                return;
            }
            server.eventBus()
                    .fire(new HttpRequestHandleEvent(
                            new RequestResponseContextImpl(exchange, this.gson, this.metadata(), client)))
                    .whenComplete((event, ex) -> {
                        if (ex != null) {
                            this.fail(exchange, ex);
                            return;
                        }
                        if (!event.result().allowed()) {
                            // a listener may have written its own response already
                            if (!hasResponded(exchange)) {
                                this.sendError(exchange, "Forbidden", 403);
                            }
                            return;
                        }
                        this.dispatch(exchange);
                    });
        } catch (Exception e) {
            this.fail(exchange, e);
        }
    }

    private void dispatch(HttpExchange exchange) {
        try {
            this.writeContentType(exchange);
            plugin.getLogger().debug("Performing request '" + metadata().route() + "'");
            handle0(exchange);
            plugin.getLogger().debug("Request '" + metadata().route() + "' dispatched");
        } catch (Exception e) {
            this.fail(exchange, e);
        }
    }

    private boolean isExactPath(HttpExchange exchange) {
        String contextPath = exchange.getHttpContext().getPath();
        String path = exchange.getRequestURI().getPath();
        return path.equals(contextPath) || path.equals(contextPath + "/");
    }

    private boolean isAuthenticated(HttpExchange exchange) {
        String obtained = exchange.getRequestHeaders().getFirst("X-secret");
        if (obtained == null) {
            return false;
        }
        // constant time comparison, so the secret cannot be guessed from response timings
        return MessageDigest.isEqual(
                obtained.getBytes(StandardCharsets.UTF_8),
                this.plugin.getConfig().getSecret().getBytes(StandardCharsets.UTF_8));
    }

    protected static boolean hasResponded(HttpExchange exchange) {
        return exchange.getResponseCode() != -1;
    }

    /** The address of the client, taking trusted reverse proxies into account. */
    protected static InetSocketAddress clientAddress(HttpExchange exchange) {
        Object attribute = exchange.getAttribute(CLIENT_ADDRESS_ATTRIBUTE);
        return attribute instanceof InetSocketAddress address ? address : exchange.getRemoteAddress();
    }

    /** Log the failure and answer with 500, unless a response was already sent. */
    protected void fail(HttpExchange exchange, Throwable error) {
        Throwable cause = error;
        while ((cause instanceof CompletionException || cause instanceof ExecutionException)
                && cause.getCause() != null) {
            cause = cause.getCause();
        }
        plugin.getLogger()
                .error(
                        "Exception during handling of request '"
                                + metadata().route()
                                + "' registered by '"
                                + metadata().identifier().asName()
                                + "'",
                        cause);
        if (hasResponded(exchange)) {
            exchange.close();
            return;
        }
        this.sendError(exchange, "Internal Server Error", 500);
    }

    protected WebMessengerPlugin getPlugin() {
        return this.plugin;
    }

    protected void handleGenericErrorResponse(HttpExchange exchange, String errorMessage, int code) throws IOException {
        JsonObject responseBody = new JsonObject();
        responseBody.addProperty("message", errorMessage);
        this.respond(exchange, responseBody, code);
    }

    /** Like {@link #handleGenericErrorResponse}, but logs I/O errors instead of throwing them. */
    protected void sendError(HttpExchange exchange, String errorMessage, int code) {
        try {
            this.handleGenericErrorResponse(exchange, errorMessage, code);
        } catch (IOException e) {
            plugin.getLogger().error("IO while trying to respond", e);
            exchange.close();
        }
    }

    protected void respond(HttpExchange exchange, CompletableFuture<JsonObject> response, int code) {
        this.respond(exchange, response.thenApply(resp -> new TwoValue<>(resp, code)));
    }

    protected void respond(HttpExchange exchange, CompletableFuture<TwoValue<JsonObject, Integer>> response) {
        response.whenComplete((resp, ex) -> {
            if (ex != null) {
                this.fail(exchange, ex);
                return;
            }
            try {
                this.respond(exchange, resp.first(), resp.second());
            } catch (Exception e) {
                this.fail(exchange, e);
            }
        });
    }

    protected void respond(HttpExchange exchange, JsonElement response, int code) throws IOException {
        JsonObject responseObject = new JsonObject();
        responseObject.addProperty("code", code);
        responseObject.add("response", response);
        byte[] respByte = gson.toJson(responseObject).getBytes(StandardCharsets.UTF_8);
        if (!exchange.getResponseHeaders().containsKey("Content-Type")) {
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        }
        try {
            exchange.sendResponseHeaders(code, respByte.length);
            exchange.getResponseBody().write(respByte);
        } finally {
            exchange.close();
        }
    }

    protected void writeContentType(HttpExchange exchange) {
        if (!exchange.getResponseHeaders().containsKey("Content-Type")) {
            exchange.getResponseHeaders().add("Content-Type", "application/json; charset=utf-8");
        }
    }

    /**
     * Read the request body as a JSON object. On failure an error response has been sent and {@code
     * null} is returned.
     */
    protected JsonObject readJsonObject(HttpExchange exchange) throws IOException {
        InputStream in = exchange.getRequestBody();
        byte[] body = in == null ? new byte[0] : in.readNBytes(MAX_BODY_BYTES + 1);
        if (body.length > MAX_BODY_BYTES) {
            handleGenericErrorResponse(exchange, "Request body too large", 413);
            return null;
        }
        if (body.length == 0) {
            handleGenericErrorResponse(exchange, "Expected a JSON object body, got nothing", 400);
            return null;
        }
        JsonElement element;
        try {
            element = JsonParser.parseString(new String(body, StandardCharsets.UTF_8));
        } catch (JsonParseException e) {
            this.handleGenericErrorResponse(exchange, "Bad request: malformed JSON", 400);
            return null;
        }
        if (!element.isJsonObject()) {
            this.handleGenericErrorResponse(exchange, "Expected a JSON object body", 400);
            return null;
        }
        return element.getAsJsonObject();
    }

    /** Get a string member of the object, or {@code null} if it is missing or not a string. */
    protected static String stringField(JsonObject object, String key) {
        JsonElement element = object.get(key);
        if (element == null
                || !element.isJsonPrimitive()
                || !element.getAsJsonPrimitive().isString()) {
            return null;
        }
        return element.getAsString();
    }
}
