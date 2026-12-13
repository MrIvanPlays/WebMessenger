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

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ClientAddressResolverTest {

    private static final InetSocketAddress PROXY = new InetSocketAddress(InetAddress.ofLiteral("10.0.0.1"), 4000);
    private static final Set<InetAddress> TRUSTED =
            Set.of(InetAddress.ofLiteral("10.0.0.1"), InetAddress.ofLiteral("10.0.0.2"));

    private static String resolve(InetSocketAddress remote, List<String> xff, Set<InetAddress> trusted) {
        return ClientAddressResolver.resolve(remote, xff, trusted).getAddress().getHostAddress();
    }

    @Test
    void ignoresHeaderWithoutTrustedProxies() {
        assertEquals("10.0.0.1", resolve(PROXY, List.of("1.2.3.4"), Set.of()));
    }

    @Test
    void ignoresHeaderFromUntrustedPeer() {
        var direct = new InetSocketAddress(InetAddress.ofLiteral("5.6.7.8"), 4000);
        assertEquals("5.6.7.8", resolve(direct, List.of("1.2.3.4"), TRUSTED));
    }

    @Test
    void usesRightMostUntrustedHop() {
        // the client may prepend anything it likes; only hops added by trusted proxies count
        assertEquals("1.2.3.4", resolve(PROXY, List.of("9.9.9.9, 1.2.3.4, 10.0.0.2"), TRUSTED));
        assertEquals("1.2.3.4", resolve(PROXY, List.of("9.9.9.9", "1.2.3.4"), TRUSTED));
    }

    @Test
    void fallsBackToPeerOnGarbage() {
        assertEquals("10.0.0.1", resolve(PROXY, List.of("not-an-ip"), TRUSTED));
        assertEquals("10.0.0.1", resolve(PROXY, List.of("10.0.0.2"), TRUSTED));
        assertEquals("10.0.0.1", resolve(PROXY, null, TRUSTED));
    }
}
