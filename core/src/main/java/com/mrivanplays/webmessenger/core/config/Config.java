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
package com.mrivanplays.webmessenger.core.config;

import com.mrivanplays.annotationconfig.core.annotations.ConfigVersion;
import com.mrivanplays.annotationconfig.core.annotations.Key;
import com.mrivanplays.annotationconfig.core.annotations.comment.Comment;
import java.util.ArrayList;
import java.util.List;

@ConfigVersion(
        value = 1,
        comments = {
            "This is the config version used for updating the config",
            "Do not change it unless you want stuff to break."
        })
@Comment("Configuration file of WebMessenger")
@SuppressWarnings("FieldMayBeFinal")
public class Config {

    /** The secret that older versions shipped with. Treated the same as an empty secret. */
    public static final String LEGACY_DEFAULT_SECRET = "43ab005peek2ehrje";

    public static final int DEFAULT_RATE_LIMIT = 3;

    @Comment("Port to listen to")
    private int port = 8082;

    @Comment("Address to bind the web server to. The default only accepts")
    @Comment("connections from this machine. Use 0.0.0.0 to listen on all")
    @Comment("interfaces, but only together with TLS (see below) or behind")
    @Comment("a reverse proxy that terminates TLS.")
    @Key("bind-address")
    private String bindAddress = "127.0.0.1";

    @Comment("A secret key which all requests should contain")
    @Comment("in the 'X-secret' request header. If a request does not")
    @Comment("contain the secret key, the web server will")
    @Comment("respond with 403 (or 'forbidden').")
    @Comment("Leave empty to have a random secret generated on startup.")
    private String secret = "";

    @Comment("Path to a PKCS12 or JKS keystore (relative to the plugin folder)")
    @Comment("used to serve HTTPS. Leave empty to serve plain HTTP.")
    @Key("tls-keystore")
    private String tlsKeystore = "";

    @Comment("Password of the TLS keystore")
    @Key("tls-keystore-password")
    private String tlsKeystorePassword = "";

    @Comment("Shall a rate limiter be used, how many requests")
    @Comment("need to pass in the given time before a rate limit occurs")
    @Comment("Default settings are 3 requests in 5 seconds, more will result")
    @Comment("in a rate limit")
    @Key("enable-rate-limit")
    private boolean enableRateLimit = false;

    @Comment("Minimum value of 1")
    @Key("rate-limit")
    private int rateLimit = DEFAULT_RATE_LIMIT;

    @Comment("Window in seconds. Minimum value of 1 second")
    @Key("rate-limit-time")
    private int rateLimitTime = 5;

    @Comment("IP addresses of reverse proxies in front of WebMessenger.")
    @Comment("Requests coming from these addresses are attributed to the")
    @Comment("client in their X-Forwarded-For header, for rate limiting and logging.")
    @Comment("Leave empty when WebMessenger is reached directly.")
    @Key("trusted-proxies")
    private List<String> trustedProxies = new ArrayList<>();

    @Comment("Enable debug logging messages")
    @Comment("Accepted values: true/false")
    @Key("enable-debug")
    private boolean enableDebug = false;

    public int getPort() {
        return port;
    }

    public String getBindAddress() {
        return bindAddress == null ? "" : bindAddress.trim();
    }

    public String getSecret() {
        return secret == null ? "" : secret;
    }

    public void setSecret(String secret) {
        this.secret = secret;
    }

    public String getTlsKeystore() {
        return tlsKeystore == null ? "" : tlsKeystore.trim();
    }

    public String getTlsKeystorePassword() {
        return tlsKeystorePassword == null ? "" : tlsKeystorePassword;
    }

    public boolean isRateLimitEnabled() {
        return this.enableRateLimit;
    }

    public int getRawRateLimit() {
        return rateLimit;
    }

    public int getRawRateLimitTime() {
        return rateLimitTime;
    }

    public List<String> getTrustedProxies() {
        return trustedProxies == null ? List.of() : trustedProxies;
    }

    public boolean isDebugEnabled() {
        return this.enableDebug;
    }
}
