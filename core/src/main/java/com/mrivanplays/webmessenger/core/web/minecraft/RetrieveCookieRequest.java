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
package com.mrivanplays.webmessenger.core.web.minecraft;

import com.google.gson.JsonObject;
import com.mrivanplays.webmessenger.api.request.RequestMetadata;
import com.mrivanplays.webmessenger.core.WebMessengerPlugin;
import com.mrivanplays.webmessenger.core.util.Either;
import com.mrivanplays.webmessenger.core.util.TwoValue;
import com.mrivanplays.webmessenger.core.util.Utils;
import com.mrivanplays.webmessenger.core.web.MessengerHttpHandler;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.Base64;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

public class RetrieveCookieRequest extends MessengerHttpHandler {

    /** How long to wait for the player's client to answer the cookie request. */
    public static final long TIMEOUT_SECONDS = 10;

    private final RequestMetadata metadata;

    public RetrieveCookieRequest(WebMessengerPlugin plugin) {
        super(plugin);
        this.metadata = RequestMetadata.simpleGet(
                WebMessengerPlugin.API_IDENTIFIER,
                "/retrieveCookie",
                "Get a stored cookie in a player's client in Base64 encoded string. Usage: /retrieveCookie?<name or"
                        + " uuid>=<name or uuid of player>&cookieId=<cookie:id>");
    }

    @Override
    public RequestMetadata metadata() {
        return this.metadata;
    }

    @Override
    protected void handle0(HttpExchange exchange) throws IOException {
        var attributes = Utils.getAttributes(exchange.getRequestURI());
        var nameAttr = attributes.get("name");
        var uuidAttr = attributes.get("uuid");

        if (nameAttr == null && uuidAttr == null) {
            super.handleGenericErrorResponse(exchange, "No name or uuid of a player provided", 400);
            return;
        }
        var cookieIdAttr = attributes.get("cookieId");
        if (cookieIdAttr == null) {
            super.handleGenericErrorResponse(exchange, "No cookie id provided", 400);
            return;
        }
        if (!Utils.isValidCookieId(cookieIdAttr)) {
            super.handleGenericErrorResponse(
                    exchange, "Expected namespace:path cookie id style, got " + cookieIdAttr, 400);
            return;
        }
        Either<String, UUID> reqInfo;
        if (nameAttr != null) {
            reqInfo = Either.left(nameAttr);
        } else {
            try {
                reqInfo = Either.right(UUID.fromString(uuidAttr));
            } catch (IllegalArgumentException e) {
                super.handleGenericErrorResponse(exchange, "Invalid uuid provided", 400);
                return;
            }
        }
        this.respond(exchange, this.createResponseBody(reqInfo, cookieIdAttr));
    }

    private CompletableFuture<TwoValue<JsonObject, Integer>> createResponseBody(
            Either<String, UUID> reqInfo, String cookieIdAttr) {
        return this.getPlugin()
                .getDataProvider()
                .retrieveCookieFor(reqInfo, cookieIdAttr)
                .orTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                .handle((b, ex) -> {
                    JsonObject response = new JsonObject();
                    if (ex != null) {
                        Throwable cause =
                                ex instanceof CompletionException && ex.getCause() != null ? ex.getCause() : ex;
                        if (cause instanceof TimeoutException) {
                            response.addProperty("message", "The player's client did not answer in time");
                            return new TwoValue<>(response, 504);
                        }
                        throw ex instanceof CompletionException ce ? ce : new CompletionException(ex);
                    }
                    if (b == null) {
                        response.addProperty("message", "No cookie " + cookieIdAttr + " found for the provided player");
                        return new TwoValue<>(response, 404);
                    }
                    response.addProperty("cookie", Base64.getEncoder().encodeToString(b));
                    return new TwoValue<>(response, 200);
                });
    }
}
