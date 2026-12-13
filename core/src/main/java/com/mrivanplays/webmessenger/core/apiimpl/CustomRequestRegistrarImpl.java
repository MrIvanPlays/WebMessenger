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

import com.mrivanplays.webmessenger.api.request.CustomRequest;
import com.mrivanplays.webmessenger.api.request.CustomRequestRegistrar;
import com.mrivanplays.webmessenger.api.request.RequestMetadata;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import org.jspecify.annotations.NullMarked;
import org.jspecify.annotations.Nullable;

/** Routes are matched case-sensitively, the same way the HTTP server matches them. */
@NullMarked
public class CustomRequestRegistrarImpl implements CustomRequestRegistrar {

    @NullMarked
    public interface Observer {

        void onRequestRegistered(CustomRequest request);

        void onRequestUnregistered(CustomRequest request);
    }

    private final Map<String, CustomRequest> registrar = new ConcurrentHashMap<>();
    private final Predicate<String> reservedRoutes;
    private volatile @Nullable Observer observer;

    /**
     * @param reservedRoutes routes that belong to WebMessenger itself and cannot be registered
     */
    public CustomRequestRegistrarImpl(Predicate<String> reservedRoutes) {
        this.reservedRoutes = Objects.requireNonNull(reservedRoutes, "reservedRoutes");
    }

    public void setObserver(@Nullable Observer observer) {
        this.observer = observer;
    }

    @Override
    public void registerRequest(CustomRequest request) {
        Objects.requireNonNull(request, "request");
        String route = request.metadata().route();
        if (reservedRoutes.test(route)) {
            throw new IllegalArgumentException("Route '" + route + "' is reserved by WebMessenger");
        }
        CustomRequest wrapped = new CustomRequestWrapper(request);
        CustomRequest current = registrar.putIfAbsent(route, wrapped);
        if (current != null) {
            throw new IllegalArgumentException("Route '"
                    + route
                    + "' is already registered by "
                    + current.metadata().identifier().asName());
        }
        Observer observer = this.observer;
        if (observer != null) {
            observer.onRequestRegistered(wrapped);
        }
    }

    @Override
    public void unregisterRequest(RequestMetadata metadata) {
        Objects.requireNonNull(metadata, "metadata");
        CustomRequest current = registrar.get(metadata.route());
        if (current == null
                || !current.metadata().identifier().equals(metadata.identifier())
                || current.metadata().type() != metadata.type()) {
            return;
        }
        if (registrar.remove(metadata.route(), current)) {
            Observer observer = this.observer;
            if (observer != null) {
                observer.onRequestUnregistered(current);
            }
        }
    }

    /**
     * Remove a request whose registration was rejected (e.g. cancelled by an event listener). The
     * observer is not notified.
     */
    public void discard(CustomRequest registered) {
        registrar.remove(registered.metadata().route(), registered);
    }

    /** Whether the given (wrapped) request is still the one registered for its route. */
    public boolean isRegistered(CustomRequest registered) {
        return registrar.get(registered.metadata().route()) == registered;
    }

    /** Snapshot of the registered (wrapped) requests. */
    public Collection<CustomRequest> requests() {
        return List.copyOf(registrar.values());
    }

    @Override
    public boolean isRouteAvailable(String route) {
        validateRoute(route);
        return !reservedRoutes.test(route) && !registrar.containsKey(route);
    }

    @Override
    public Optional<RequestMetadata> metadataOf(String route) {
        validateRoute(route);
        return Optional.ofNullable(registrar.get(route)).map(CustomRequest::metadata);
    }

    private static void validateRoute(String route) {
        Objects.requireNonNull(route, "route");
        if (route.isEmpty() || route.charAt(0) != '/') {
            throw new IllegalArgumentException("route must start with '/'");
        }
    }
}
