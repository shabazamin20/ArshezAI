package com.hragent.util;

import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Simple in-memory rate limiter for the public /validate endpoint.
 *
 * Tracks request timestamps per key (e.g. IP address).
 * Allows at most maxRequests per windowSeconds for each key.
 *
 * Thread-safe via ConcurrentHashMap + synchronized per-key deque.
 * Old entries are evicted lazily on each check — no background thread needed.
 */
@Component
public class SimpleRateLimiter {

    private static final int MAX_REQUESTS = 10;
    private static final int WINDOW_SECONDS = 60;

    // key → timestamps of recent requests within the window
    private final ConcurrentHashMap<String, Deque<Instant>> store = new ConcurrentHashMap<>();

    /**
     * @return true if the request is allowed, false if rate limit exceeded
     */
    public boolean isAllowed(String key) {
        Instant now = Instant.now();
        Instant windowStart = now.minusSeconds(WINDOW_SECONDS);

        Deque<Instant> timestamps = store.computeIfAbsent(key, k -> new ArrayDeque<>());

        synchronized (timestamps) {
            // Evict timestamps older than the window
            while (!timestamps.isEmpty() && timestamps.peekFirst().isBefore(windowStart)) {
                timestamps.pollFirst();
            }

            if (timestamps.size() >= MAX_REQUESTS) {
                return false;   // rate limit hit
            }

            timestamps.addLast(now);
            return true;
        }
    }
}
