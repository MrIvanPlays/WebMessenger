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

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.LongSupplier;
import org.jspecify.annotations.NullMarked;

/** Represents a simple window based rate limiter */
@NullMarked
public final class SimpleRateLimiter implements RateLimiter {

    /**
     * Create a new rate limiter
     *
     * @param settings rate limit settings
     * @return new simple rate limiter
     */
    public static SimpleRateLimiter of(Settings settings) {
        return new SimpleRateLimiter(settings, System::currentTimeMillis);
    }

    static SimpleRateLimiter of(Settings settings, LongSupplier clock) {
        return new SimpleRateLimiter(settings, clock);
    }

    private final Settings settings;
    private final LongSupplier clock;
    private final Map<InetAddress, Deque<Long>> stored = new ConcurrentHashMap<>();
    private volatile long lastPurge;

    private SimpleRateLimiter(Settings settings, LongSupplier clock) {
        this.settings = Objects.requireNonNull(settings, "settings");
        this.clock = clock;
        this.lastPurge = clock.getAsLong();
    }

    /** {@inheritDoc} */
    @Override
    public Settings settings() {
        return settings;
    }

    /** {@inheritDoc} */
    @Override
    public boolean process(InetSocketAddress address) {
        Objects.requireNonNull(address, "address");
        long now = clock.getAsLong();
        this.purgeIdle(now);
        boolean[] allowed = new boolean[1];
        // compute() runs atomically per address, so concurrent requests from one address
        // and the idle purge cannot interleave
        stored.compute(address.getAddress(), (_, timestamps) -> {
            Deque<Long> ts = timestamps == null ? new ArrayDeque<>() : timestamps;
            prune(ts, now);
            if (ts.size() < settings.threshold()) {
                ts.addLast(now);
                allowed[0] = true;
            }
            return ts;
        });
        return allowed[0];
    }

    /** {@inheritDoc} */
    @Override
    public long remainingRequests(InetSocketAddress address) {
        Objects.requireNonNull(address, "address");
        long now = clock.getAsLong();
        long[] used = new long[1];
        stored.computeIfPresent(address.getAddress(), (_, ts) -> {
            prune(ts, now);
            used[0] = ts.size();
            return ts.isEmpty() ? null : ts;
        });
        return Math.max(0, settings.threshold() - used[0]);
    }

    int trackedAddresses() {
        return stored.size();
    }

    private void prune(Deque<Long> timestamps, long now) {
        long cutoff = now - settings.windowPeriod().toMillis();
        while (!timestamps.isEmpty() && timestamps.getFirst() <= cutoff) {
            timestamps.removeFirst();
        }
    }

    // Drops addresses that have made no request within the window, at most once per window.
    private void purgeIdle(long now) {
        if (now - lastPurge < settings.windowPeriod().toMillis()) {
            return;
        }
        lastPurge = now;
        for (InetAddress address : stored.keySet()) {
            stored.computeIfPresent(address, (_, ts) -> {
                prune(ts, now);
                return ts.isEmpty() ? null : ts;
            });
        }
    }
}
