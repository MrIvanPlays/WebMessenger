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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.URI;
import java.util.Map;
import org.junit.jupiter.api.Test;

class UtilsTest {

    private static Map<String, String> parse(String query) {
        return Utils.getAttributes(URI.create("http://localhost/path" + query));
    }

    @Test
    void parsesAndDecodes() {
        assertEquals(Map.of("name", "a b", "x", "1=2"), parse("?name=a%20b&x=1%3D2"));
        assertEquals(Map.of("name", "a+b"), parse("?name=a%2Bb"));
    }

    @Test
    void toleratesMalformedInput() {
        assertEquals(Map.of(), parse(""));
        assertEquals(Map.of(), parse("?name="));
        assertEquals(Map.of(), parse("?name"));
        assertEquals(Map.of(), parse("?=value"));
        assertEquals(Map.of("a", "1=2"), parse("?a=1=2"));
        assertEquals(Map.of("a", "first"), parse("?a=first&a=second"));
        assertEquals(Map.of("a", "1"), parse("?&&a=1&"));
    }

    @Test
    void validatesCookieIds() {
        assertTrue(Utils.isValidCookieId("myplugin:session"));
        assertTrue(Utils.isValidCookieId("my_plugin:some/path.v2"));
        assertFalse(Utils.isValidCookieId("nocolon"));
        assertFalse(Utils.isValidCookieId("Upper:case"));
        assertFalse(Utils.isValidCookieId("a:b:c"));
        assertFalse(Utils.isValidCookieId(":path"));
    }
}
