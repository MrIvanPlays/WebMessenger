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
package com.mrivanplays.webmessenger.core.web.generic;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.mrivanplays.webmessenger.api.request.RequestMetadata;
import com.mrivanplays.webmessenger.core.WebMessengerPlugin;
import com.mrivanplays.webmessenger.core.web.MessengerHttpHandler;
import com.mrivanplays.webmessenger.core.web.WebServerBootstrap;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;

public class AvailableRequestsRequest extends MessengerHttpHandler {

    private final RequestMetadata metadata;
    private final WebServerBootstrap server;

    public AvailableRequestsRequest(WebMessengerPlugin plugin, WebServerBootstrap server) {
        super(plugin);
        this.server = server;
        this.metadata = RequestMetadata.simpleGet(
                WebMessengerPlugin.API_IDENTIFIER, "/availableRequests", "List the routes this server handles.");
    }

    @Override
    public RequestMetadata metadata() {
        return metadata;
    }

    @Override
    protected void handle0(HttpExchange exchange) throws IOException {
        JsonArray array = new JsonArray();
        for (RequestMetadata request : server.availableRequests()) {
            JsonObject obj = new JsonObject();
            obj.addProperty("type", request.type().name());
            obj.addProperty("route", request.route());
            if (request.description() != null) {
                obj.addProperty("description", request.description());
            }
            array.add(obj);
        }
        this.respond(exchange, array, 200);
    }
}
