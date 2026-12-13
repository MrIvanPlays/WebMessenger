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
package com.mrivanplays.webmessenger.core;

import com.mrivanplays.annotationconfig.yaml.YamlConfig;
import com.mrivanplays.webmessenger.api.Identifier;
import com.mrivanplays.webmessenger.api.WebMessengerServer;
import com.mrivanplays.webmessenger.api.ratelimit.RateLimiter;
import com.mrivanplays.webmessenger.core.config.Config;
import com.mrivanplays.webmessenger.core.log.PluginLogger;
import com.mrivanplays.webmessenger.core.web.WebServerBootstrap;
import java.io.File;
import java.net.InetAddress;
import java.nio.file.Path;
import java.security.SecureRandom;
import java.time.Duration;
import java.util.Base64;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.Executor;

public final class WebMessengerPlugin {

    public static final Identifier API_IDENTIFIER = new Identifier("webmessenger", "plugin");

    private static final int MIN_SECRET_LENGTH = 16;

    private ServerDataProvider dataProvider;
    private final PluginLogger logger;
    private Executor asyncExecutor;
    private Config config;
    private final Path dataDirectory;
    private String pluginVersion;
    private RateLimiter.Settings rateLimitSettings;
    private Set<InetAddress> trustedProxies = Set.of();

    private WebServerBootstrap webBootstrap;

    public WebMessengerPlugin(PluginLogger logger, Path dataDirectory) {
        this(logger, dataDirectory, "unknown");
    }

    public WebMessengerPlugin(PluginLogger logger, Path dataDirectory, String pluginVersion) {
        this.logger = logger;
        this.dataDirectory = dataDirectory;
        this.pluginVersion = pluginVersion;
    }

    public void enable() {
        this.initConfig();
        webBootstrap = new WebServerBootstrap(this);
        WebMessengerServer.setInstance(webBootstrap);
        webBootstrap.boot();
    }

    private void initConfig() {
        this.config = new Config();
        File configFile = new File(this.dataDirectory.toFile(), "config.yml");
        YamlConfig.getConfigResolver().loadOrDump(this.config, configFile);

        String secret = this.config.getSecret();
        if (secret.isBlank() || secret.equals(Config.LEGACY_DEFAULT_SECRET)) {
            this.config.setSecret(generateSecret());
            YamlConfig.getConfigResolver().dump(this.config, configFile);
            this.logger.info("Generated a new random secret and saved it to config.yml");
        } else if (secret.length() < MIN_SECRET_LENGTH) {
            this.logger.warn("The secret in config.yml is shorter than " + MIN_SECRET_LENGTH
                    + " characters. Use a longer, random secret.");
        }

        if (this.config.isDebugEnabled()) {
            this.logger.info("Debug messages enabled");
            this.logger.enableDebugMessages();
        }

        int rateLimit = this.config.getRawRateLimit();
        if (rateLimit < 1) {
            this.logger.warn(
                    "rate-limit must be at least 1 (got " + rateLimit + "), using " + Config.DEFAULT_RATE_LIMIT);
            rateLimit = Config.DEFAULT_RATE_LIMIT;
        }
        int rateLimitTime = this.config.getRawRateLimitTime();
        if (rateLimitTime < 1) {
            this.logger.warn("rate-limit-time must be at least 1 second (got " + rateLimitTime + "), using 1");
            rateLimitTime = 1;
        }
        this.rateLimitSettings = RateLimiter.Settings.of(Duration.ofSeconds(rateLimitTime), rateLimit);
        if (this.config.isRateLimitEnabled()) {
            this.logger.info("Rate limiter enabled: " + rateLimit + " requests per " + rateLimitTime + "s");
        }

        Set<InetAddress> proxies = new HashSet<>();
        for (String proxy : this.config.getTrustedProxies()) {
            try {
                proxies.add(InetAddress.ofLiteral(proxy.trim()));
            } catch (IllegalArgumentException e) {
                this.logger.warn("Ignoring trusted proxy '" + proxy + "': not an IP address");
            }
        }
        this.trustedProxies = Collections.unmodifiableSet(proxies);
    }

    private static String generateSecret() {
        byte[] bytes = new byte[32];
        new SecureRandom().nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    public void disable() {
        if (webBootstrap != null) {
            webBootstrap.shutdown();
            WebMessengerServer.clearInstance(webBootstrap);
            webBootstrap = null;
        }
    }

    public ServerDataProvider getDataProvider() {
        return dataProvider;
    }

    public void setDataProvider(ServerDataProvider dataProvider) {
        this.dataProvider = dataProvider;
    }

    public PluginLogger getLogger() {
        return logger;
    }

    public Executor getAsyncExecutor() {
        return asyncExecutor;
    }

    public void setAsyncExecutor(Executor async) {
        this.asyncExecutor = async;
    }

    public Config getConfig() {
        return config;
    }

    public Path getDataDirectory() {
        return dataDirectory;
    }

    public RateLimiter.Settings getRateLimitSettings() {
        return rateLimitSettings;
    }

    public Set<InetAddress> getTrustedProxies() {
        return trustedProxies;
    }

    public WebServerBootstrap getWebServer() {
        return webBootstrap;
    }

    public String getPluginVersion() {
        return pluginVersion;
    }

    public void setPluginVersion(String pluginVersion) {
        this.pluginVersion = pluginVersion;
    }
}
