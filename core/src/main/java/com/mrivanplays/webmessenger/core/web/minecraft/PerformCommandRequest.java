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
import com.mrivanplays.webmessenger.core.util.TwoValue;
import com.mrivanplays.webmessenger.core.web.MessengerHttpHandler;
import com.sun.net.httpserver.HttpExchange;
import java.io.IOException;

public class PerformCommandRequest extends MessengerHttpHandler {

    private final RequestMetadata metadata;

    public PerformCommandRequest(WebMessengerPlugin plugin) {
        super(plugin);
        this.metadata = RequestMetadata.simplePost(
                WebMessengerPlugin.API_IDENTIFIER,
                "/executeCommand",
                "Perform a command of your choice on the server. Expected JSON syntax on POST: {\"command\":\"<command"
                        + " to run>\"}");
    }

    @Override
    public RequestMetadata metadata() {
        return metadata;
    }

    // expected payload: "{"command":"<command to run>"}"
    @Override
    protected void handle0(HttpExchange exchange) throws IOException {
        JsonObject object = this.readJsonObject(exchange);
        if (object == null) {
            // readJsonObject handled error already, return
            return;
        }
        String command = stringField(object, "command");
        if (command == null || command.isBlank()) {
            handleGenericErrorResponse(exchange, "Expected a non-empty string 'command'", 400);
            return;
        }
        getPlugin()
                .getLogger()
                .info("Executing console command requested by "
                        + clientAddress(exchange).getAddress().getHostAddress()
                        + ": "
                        + command);
        this.respond(
                exchange, getPlugin().getDataProvider().performCommand(command).thenApply(success -> {
                    JsonObject response = new JsonObject();
                    if (success) {
                        response.addProperty("message", "Success");
                        return new TwoValue<>(response, 200);
                    }
                    response.addProperty("message", "Command execution failed");
                    return new TwoValue<>(response, 502);
                }));
    }
}
