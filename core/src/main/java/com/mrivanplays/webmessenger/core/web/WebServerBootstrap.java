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

import com.mrivanplays.events.EventBus;
import com.mrivanplays.webmessenger.api.Platform;
import com.mrivanplays.webmessenger.api.WebMessengerServer;
import com.mrivanplays.webmessenger.api.event.CustomRequestRegisterEvent;
import com.mrivanplays.webmessenger.api.event.CustomRequestUnregisterEvent;
import com.mrivanplays.webmessenger.api.event.WebServerShutdownEvent;
import com.mrivanplays.webmessenger.api.ratelimit.RateLimiter;
import com.mrivanplays.webmessenger.api.ratelimit.SimpleRateLimiter;
import com.mrivanplays.webmessenger.api.request.CustomRequest;
import com.mrivanplays.webmessenger.api.request.CustomRequestRegistrar;
import com.mrivanplays.webmessenger.api.request.RequestMetadata;
import com.mrivanplays.webmessenger.core.WebMessengerPlugin;
import com.mrivanplays.webmessenger.core.apiimpl.CustomRequestRegistrarImpl;
import com.mrivanplays.webmessenger.core.config.Config;
import com.mrivanplays.webmessenger.core.log.EventBusExceptionLogger;
import com.mrivanplays.webmessenger.core.web.generic.AvailableRequestsRequest;
import com.mrivanplays.webmessenger.core.web.generic.NotFoundRequest;
import com.mrivanplays.webmessenger.core.web.generic.RobotsTxtEndpoint;
import com.mrivanplays.webmessenger.core.web.minecraft.PerformCommandRequest;
import com.mrivanplays.webmessenger.core.web.minecraft.PlayerInfoRequest;
import com.mrivanplays.webmessenger.core.web.minecraft.RetrieveCookieRequest;
import com.mrivanplays.webmessenger.core.web.minecraft.ServerInfoRequest;
import com.mrivanplays.webmessenger.core.web.minecraft.StoreCookieRequest;
import com.sun.net.httpserver.HttpServer;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.GeneralSecurityException;
import java.security.KeyStore;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import org.jspecify.annotations.NonNull;
import org.jspecify.annotations.Nullable;

public class WebServerBootstrap extends WebMessengerServer {

    private final WebMessengerPlugin plugin;
    private final Map<String, MessengerHttpHandler> defaultHandlers;
    private final CustomRequestRegistrarImpl customRequestRegistrar;
    private final EventBus eventBus;

    // guards server, mounted and mounting
    private final Object lock = new Object();
    private @Nullable HttpServer server;
    private final Map<String, CustomRequest> mounted = new ConcurrentHashMap<>();
    private final Set<CustomRequest> mounting = ConcurrentHashMap.newKeySet();

    private volatile @Nullable RateLimiter rateLimiter;

    public WebServerBootstrap(WebMessengerPlugin plugin) {
        this.plugin = plugin;
        this.eventBus = EventBus.createAsyncEventBus(
                plugin.getAsyncExecutor(), new EventBusExceptionLogger(plugin.getLogger()));
        Map<String, MessengerHttpHandler> handlers = new LinkedHashMap<>();
        handlers.put("/playerInfo", new PlayerInfoRequest(plugin));
        handlers.put("/serverInfo", new ServerInfoRequest(plugin));
        handlers.put("/executeCommand", new PerformCommandRequest(plugin));
        handlers.put("/", new NotFoundRequest(plugin));
        handlers.put("/robots.txt", new RobotsTxtEndpoint(plugin));
        handlers.put("/retrieveCookie", new RetrieveCookieRequest(plugin));
        handlers.put("/storeCookie", new StoreCookieRequest(plugin));
        handlers.put("/availableRequests", new AvailableRequestsRequest(plugin, this));
        this.defaultHandlers = Collections.unmodifiableMap(handlers);

        this.customRequestRegistrar = new CustomRequestRegistrarImpl(this.defaultHandlers::containsKey);
        this.customRequestRegistrar.setObserver(new CustomRequestRegistrarImpl.Observer() {
            @Override
            public void onRequestRegistered(@NonNull CustomRequest request) {
                mount(request);
            }

            @Override
            public void onRequestUnregistered(@NonNull CustomRequest request) {
                unmount(request);
            }
        });
    }

    public void boot() {
        Config config = plugin.getConfig();
        if (config.isRateLimitEnabled() && rateLimiter == null) {
            this.setRateLimiter(SimpleRateLimiter.of(plugin.getRateLimitSettings()));
        }
        HttpServer created;
        try {
            created = this.createServer(config);
        } catch (IOException | GeneralSecurityException e) {
            plugin.getLogger().error("Couldn't start server", e);
            return;
        }
        for (Map.Entry<String, MessengerHttpHandler> handlerEntry : defaultHandlers.entrySet()) {
            plugin.getLogger().debug("Registering handler " + handlerEntry.getKey());
            created.createContext(handlerEntry.getKey(), handlerEntry.getValue());
        }
        created.setExecutor(plugin.getAsyncExecutor());
        created.start();
        synchronized (lock) {
            server = created;
        }

        InetSocketAddress bound = created.getAddress();
        boolean tls = created instanceof HttpsServer;
        plugin.getLogger()
                .info("HTTP" + (tls ? "S" : "") + " server running at "
                        + bound.getAddress().getHostAddress() + ":" + bound.getPort());
        if (!tls && !bound.getAddress().isLoopbackAddress()) {
            plugin.getLogger()
                    .warn("The web server is reachable from other machines over plain HTTP: the secret and all"
                            + " data are sent unencrypted. Configure tls-keystore or put WebMessenger behind a"
                            + " reverse proxy that terminates TLS.");
        }
        plugin.getLogger()
                .info("Running on " + plugin.getDataProvider().type().prettyName() + " Minecraft server software");

        // requests registered before the server started
        for (CustomRequest request : customRequestRegistrar.requests()) {
            this.mount(request);
        }
    }

    private HttpServer createServer(Config config) throws IOException, GeneralSecurityException {
        String bindAddress = config.getBindAddress();
        InetSocketAddress address = bindAddress.isEmpty()
                ? new InetSocketAddress(config.getPort())
                : new InetSocketAddress(bindAddress, config.getPort());
        if (address.isUnresolved()) {
            throw new IOException("Cannot resolve bind-address '" + bindAddress + "'");
        }
        if (config.getTlsKeystore().isEmpty()) {
            return HttpServer.create(address, 0);
        }
        HttpsServer https = HttpsServer.create(address, 0);
        https.setHttpsConfigurator(new HttpsConfigurator(this.createSslContext(config)));
        return https;
    }

    private SSLContext createSslContext(Config config) throws IOException, GeneralSecurityException {
        Path keystorePath = plugin.getDataDirectory().resolve(config.getTlsKeystore());
        if (!Files.isRegularFile(keystorePath)) {
            throw new IOException("TLS keystore " + keystorePath + " does not exist");
        }
        char[] password = config.getTlsKeystorePassword().toCharArray();
        // detects PKCS12 and JKS
        KeyStore keyStore = KeyStore.getInstance(keystorePath.toFile(), password);
        KeyManagerFactory keyManagers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm());
        keyManagers.init(keyStore, password);
        SSLContext context = SSLContext.getInstance("TLS");
        context.init(keyManagers.getKeyManagers(), null, null);
        return context;
    }

    private void mount(CustomRequest request) {
        RequestMetadata metadata = request.metadata();
        synchronized (lock) {
            // not running yet: boot() mounts it; already in progress: nothing to do
            if (server == null || !mounting.add(request)) {
                return;
            }
        }
        eventBus.fire(new CustomRequestRegisterEvent(metadata)).whenComplete((event, ex) -> {
            if (ex != null || !event.result().allowed()) {
                synchronized (lock) {
                    mounting.remove(request);
                }
                customRequestRegistrar.discard(request);
                if (ex != null) {
                    plugin.getLogger().error("Exception while registering route '" + metadata.route() + "'", ex);
                } else {
                    plugin.getLogger()
                            .info("Registration of route '" + metadata.route() + "' by '"
                                    + metadata.identifier().asName() + "' was cancelled by an event listener");
                }
                return;
            }
            synchronized (lock) {
                HttpServer current = server;
                // unregistered or shut down while the event was being handled
                if (current == null || !mounting.contains(request) || !customRequestRegistrar.isRegistered(request)) {
                    mounting.remove(request);
                    return;
                }
                current.createContext(metadata.route(), new CustomRequestRegistration(plugin, request));
                mounted.put(metadata.route(), request);
            }
            plugin.getLogger()
                    .info("Identifier '" + metadata.identifier().asName() + "' registered route '" + metadata.route()
                            + "'");
        });
    }

    private void unmount(CustomRequest request) {
        RequestMetadata metadata = request.metadata();
        boolean removed;
        synchronized (lock) {
            mounting.remove(request);
            removed = mounted.remove(metadata.route(), request);
            if (removed && server != null) {
                server.removeContext(metadata.route());
            }
        }
        if (removed) {
            eventBus.fireAndForget(new CustomRequestUnregisterEvent(metadata));
            plugin.getLogger()
                    .info("Identifier '" + metadata.identifier().asName() + "' unregistered route '" + metadata.route()
                            + "'");
        }
    }

    /** Metadata of every route currently served, except the catch-all not found handler. */
    public List<RequestMetadata> availableRequests() {
        List<RequestMetadata> list = new ArrayList<>();
        for (Map.Entry<String, MessengerHttpHandler> entry : defaultHandlers.entrySet()) {
            if (!entry.getKey().equals("/")) {
                list.add(entry.getValue().metadata());
            }
        }
        for (CustomRequest request : mounted.values()) {
            list.add(request.metadata());
        }
        return list;
    }

    /** The address the server is listening on, or {@code null} if it is not running. */
    public @Nullable InetSocketAddress address() {
        synchronized (lock) {
            return server == null ? null : server.getAddress();
        }
    }

    public void shutdown() {
        HttpServer current;
        synchronized (lock) {
            current = server;
            server = null;
            mounted.clear();
            mounting.clear();
        }
        if (current != null) {
            plugin.getLogger().info("Waiting on HTTP server to shutdown");
            current.stop(2);
            plugin.getLogger().info("HTTP server shutdown success");
            eventBus.fireAndForget(new WebServerShutdownEvent());
        }
    }

    @Override
    @NonNull
    public Optional<RateLimiter> rateLimiter() {
        return Optional.ofNullable(rateLimiter);
    }

    @Override
    public void setRateLimiter(@Nullable RateLimiter rateLimiter) {
        plugin.getLogger().debug("Rate limiter changed");
        this.rateLimiter = rateLimiter;
    }

    @Override
    @NonNull
    public String version() {
        return plugin.getPluginVersion();
    }

    @Override
    @NonNull
    public Platform platform() {
        return plugin.getDataProvider().type();
    }

    @Override
    @NonNull
    public CustomRequestRegistrar customRequestRegistrar() {
        return customRequestRegistrar;
    }

    @Override
    @NonNull
    public EventBus eventBus() {
        return this.eventBus;
    }
}
