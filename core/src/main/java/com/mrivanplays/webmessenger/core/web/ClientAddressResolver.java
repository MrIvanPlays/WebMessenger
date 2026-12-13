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

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Set;

/**
 * Works out the address of the client that made a request. When the request comes from a trusted
 * reverse proxy, the right-most untrusted address of the {@code X-Forwarded-For} header is used, so
 * clients cannot spoof their address by sending the header themselves.
 */
public final class ClientAddressResolver {

    private ClientAddressResolver() {}

    public static InetSocketAddress resolve(
            InetSocketAddress remote, List<String> forwardedFor, Set<InetAddress> trustedProxies) {
        if (trustedProxies.isEmpty()
                || forwardedFor == null
                || forwardedFor.isEmpty()
                || !trustedProxies.contains(remote.getAddress())) {
            return remote;
        }
        // headers may repeat and each may contain a comma separated list; walk right to left
        for (int i = forwardedFor.size() - 1; i >= 0; i--) {
            String[] hops = forwardedFor.get(i).split(",");
            for (int j = hops.length - 1; j >= 0; j--) {
                InetAddress hop;
                try {
                    hop = InetAddress.ofLiteral(hops[j].trim());
                } catch (IllegalArgumentException e) {
                    // garbage in the header: stop trusting it and attribute the request to the proxy
                    return remote;
                }
                if (!trustedProxies.contains(hop)) {
                    return new InetSocketAddress(hop, remote.getPort());
                }
            }
        }
        return remote;
    }
}
