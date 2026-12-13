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
import com.mrivanplays.webmessenger.core.util.Utils;
import com.mrivanplays.webmessenger.core.web.MessengerHttpHandler;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;
import java.util.Base64;
import java.util.UUID;

public class StoreCookieRequest extends MessengerHttpHandler {

    private final RequestMetadata metadata;
    private static final String[] EXPECTED_BODY_KEYS = new String[] {"cookieId", "data", "forPlayer", "playerDataType"};

    public StoreCookieRequest(WebMessengerPlugin plugin) {
        super(plugin);
        var desc = """
            Store a cookie to a specific player.
            Expected POST payload: "{"cookieId":"<cookie:id>","data":"<base64 encoded cookie data>",
            "forPlayer":"player name or uuid","playerDataType":"<the data type provided, either uuid or name>"}"
            """;
        this.metadata = RequestMetadata.simplePost(WebMessengerPlugin.API_IDENTIFIER, "/storeCookie", desc);
    }

    @Override
    public RequestMetadata metadata() {
        return this.metadata;
    }

    // expected payload: "{"cookieId":"<cookie:id>","data":"<base64 encoded cookie
    // data>","forPlayer":"<player name or uuid>","playerDataType":"<uuid or name>"}"
    @Override
    protected void handle0(HttpExchange exchange) throws IOException {
        JsonObject object = this.readJsonObject(exchange);
        if (object == null) return; // exchange is already handled by readJsonObject
        for (var expected : EXPECTED_BODY_KEYS) {
            String value = stringField(object, expected);
            if (value == null || value.isEmpty()) {
                this.handleGenericErrorResponse(
                        exchange, "Expected '" + expected + "' to be a non-empty string in the POST body", 400);
                return;
            }
        }
        var info = this.resolveRequestInfo(object);
        if (info == null) {
            this.handleGenericErrorResponse(
                    exchange,
                    "Expected playerDataType 'name' or 'uuid' and a matching forPlayer, got: "
                            + stringField(object, "playerDataType"),
                    400);
            return;
        }
        String cookieId = stringField(object, "cookieId");
        if (!Utils.isValidCookieId(cookieId)) {
            this.handleGenericErrorResponse(exchange, "Expected namespace:path for cookie id, got " + cookieId, 400);
            return;
        }
        byte[] data;
        try {
            data = Base64.getDecoder().decode(stringField(object, "data"));
        } catch (IllegalArgumentException e) {
            this.handleGenericErrorResponse(exchange, "Provided data is not in a valid Base64 scheme", 400);
            return;
        }
        JsonObject response = new JsonObject();
        int code;
        if (getPlugin().getDataProvider().storeCookie(info, cookieId, data)) {
            response.addProperty("message", "Cookie " + cookieId + " has been stored successfully");
            code = 200;
        } else {
            response.addProperty("message", "Cannot store cookie: player not found");
            code = 404;
        }
        this.respond(exchange, response, code);
    }

    private Either<String, UUID> resolveRequestInfo(JsonObject object) {
        var dataType = stringField(object, "playerDataType");
        var parse = stringField(object, "forPlayer");
        if (dataType.equalsIgnoreCase("uuid")) {
            try {
                return Either.right(UUID.fromString(parse));
            } catch (IllegalArgumentException e) {
                return null;
            }
        } else if (dataType.equalsIgnoreCase("name")) {
            return Either.left(parse);
        } else {
            return null;
        }
    }
}
