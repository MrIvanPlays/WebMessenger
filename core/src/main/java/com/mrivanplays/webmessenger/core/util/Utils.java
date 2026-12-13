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
package com.mrivanplays.webmessenger.core.util;

import java.net.URI;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.regex.Pattern;

public final class Utils {

    // namespace:path, following Minecraft's resource location rules
    private static final Pattern COOKIE_ID = Pattern.compile("[a-z0-9_.-]+:[a-z0-9_./-]+");

    private Utils() {}

    /**
     * Parse the query string of the given URI. Keys and values are URL-decoded. Parameters without a
     * value or with malformed encoding are skipped. When a key is repeated, the first value wins.
     */
    public static Map<String, String> getAttributes(URI uri) {
        String query = uri.getRawQuery();
        if (query == null || query.isBlank()) {
            return Collections.emptyMap();
        }
        Map<String, String> ret = new HashMap<>();
        for (String part : query.split("&")) {
            int eq = part.indexOf('=');
            if (eq <= 0) {
                continue;
            }
            String key;
            String value;
            try {
                key = URLDecoder.decode(part.substring(0, eq), StandardCharsets.UTF_8);
                value = URLDecoder.decode(part.substring(eq + 1), StandardCharsets.UTF_8);
            } catch (IllegalArgumentException e) {
                continue;
            }
            if (key.isEmpty() || value.isEmpty()) {
                continue;
            }
            ret.putIfAbsent(key, value);
        }
        return ret;
    }

    /** Check whether the given cookie id is a valid {@code namespace:path} key. */
    public static boolean isValidCookieId(String cookieId) {
        return COOKIE_ID.matcher(cookieId).matches();
    }
}
