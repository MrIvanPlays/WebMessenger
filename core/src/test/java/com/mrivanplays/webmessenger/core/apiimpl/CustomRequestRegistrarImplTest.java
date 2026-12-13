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
package com.mrivanplays.webmessenger.core.apiimpl;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.mrivanplays.webmessenger.api.Identifier;
import com.mrivanplays.webmessenger.api.request.CustomRequest;
import com.mrivanplays.webmessenger.api.request.RequestMetadata;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class CustomRequestRegistrarImplTest {

    private static final Identifier ID = new Identifier("test", "plugin");
    private static final Identifier OTHER = new Identifier("other", "plugin");

    private final CustomRequestRegistrarImpl registrar = new CustomRequestRegistrarImpl(Set.of("/reserved")::contains);

    private static CustomRequest request(Identifier id, String route) {
        return CustomRequest.functional(RequestMetadata.simpleGet(id, route), _ -> {});
    }

    @Test
    void rejectsReservedAndDuplicateRoutes() {
        assertThrows(IllegalArgumentException.class, () -> registrar.registerRequest(request(ID, "/reserved")));
        assertFalse(registrar.isRouteAvailable("/reserved"));

        registrar.registerRequest(request(ID, "/a"));
        assertThrows(IllegalArgumentException.class, () -> registrar.registerRequest(request(OTHER, "/a")));
        // routes are case-sensitive, like the HTTP server
        registrar.registerRequest(request(ID, "/A"));
        assertEquals(2, registrar.requests().size());
    }

    @Test
    void notifiesObserver() {
        List<String> events = new ArrayList<>();
        registrar.setObserver(new CustomRequestRegistrarImpl.Observer() {
            @Override
            public void onRequestRegistered(CustomRequest request) {
                events.add("+" + request.metadata().route());
            }

            @Override
            public void onRequestUnregistered(CustomRequest request) {
                events.add("-" + request.metadata().route());
            }
        });
        CustomRequest req = request(ID, "/a");
        registrar.registerRequest(req);
        // someone else's metadata for the same route does not unregister it
        registrar.unregisterRequest(RequestMetadata.simpleGet(OTHER, "/a"));
        registrar.unregisterRequest(req.metadata());
        registrar.unregisterRequest(req.metadata());
        assertEquals(List.of("+/a", "-/a"), events);
        assertTrue(registrar.isRouteAvailable("/a"));
    }

    @Test
    void discardFreesRoute() {
        registrar.registerRequest(request(ID, "/a"));
        CustomRequest registered = registrar.requests().iterator().next();
        assertTrue(registrar.isRegistered(registered));
        registrar.discard(registered);
        assertFalse(registrar.isRegistered(registered));
        assertTrue(registrar.isRouteAvailable("/a"));
    }
}
