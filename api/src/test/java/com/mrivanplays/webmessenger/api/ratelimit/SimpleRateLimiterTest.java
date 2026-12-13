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
package com.mrivanplays.webmessenger.api.ratelimit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.net.InetSocketAddress;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.Test;

class SimpleRateLimiterTest {

    private final AtomicLong now = new AtomicLong(1_000_000);
    private final SimpleRateLimiter limiter =
            SimpleRateLimiter.of(RateLimiter.Settings.of(Duration.ofSeconds(5), 3), now::get);
    private final InetSocketAddress a = new InetSocketAddress("127.0.0.1", 1000);
    private final InetSocketAddress b = new InetSocketAddress("127.0.0.2", 1000);

    @Test
    void limitsPerAddressWithinWindow() {
        assertTrue(limiter.process(a));
        assertTrue(limiter.process(a));
        assertEquals(1, limiter.remainingRequests(a));
        assertTrue(limiter.process(a));
        assertFalse(limiter.process(a));
        assertEquals(0, limiter.remainingRequests(a));
        // other addresses are unaffected
        assertTrue(limiter.process(b));
    }

    @Test
    void windowSlides() {
        for (int i = 0; i < 3; i++) {
            assertTrue(limiter.process(a));
        }
        assertFalse(limiter.process(a));
        now.addAndGet(5_000);
        assertTrue(limiter.process(a));
        assertEquals(2, limiter.remainingRequests(a));
    }

    @Test
    void idleAddressesAreForgotten() {
        limiter.process(a);
        limiter.process(b);
        assertEquals(2, limiter.trackedAddresses());
        now.addAndGet(6_000);
        limiter.process(a);
        assertEquals(1, limiter.trackedAddresses());
    }
}
