package dev.forgex.core.ratelimit;

import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Sliding-window rate limiter for request bursts. Counters are per key (client identity) and held
 * in memory: a single-instance V1 rate limit is a guard against runaway clients, not an abuse
 * control for a multi-tenant deployment.
 */
public final class SlidingWindowRateLimiter {

    private final int capacity;
    private final long windowMillis;
    private final Map<String, Deque<Instant>> hits = new ConcurrentHashMap<>();

    public SlidingWindowRateLimiter(int capacity, long windowMillis) {
        if (capacity < 1) {
            throw new IllegalArgumentException("Rate limit capacity must be positive");
        }
        if (windowMillis < 1) {
            throw new IllegalArgumentException("Rate limit window must be positive");
        }
        this.capacity = capacity;
        this.windowMillis = windowMillis;
    }

    /** Attempts to consume one slot for the key at the given instant. */
    public boolean tryAcquire(String key, Instant now) {
        Deque<Instant> window = hits.computeIfAbsent(key, ignored -> new ArrayDeque<>());
        synchronized (window) {
            Instant boundary = now.minusMillis(windowMillis);
            while (!window.isEmpty() && window.peekFirst().isBefore(boundary)) {
                window.pollFirst();
            }
            if (window.size() >= capacity) {
                return false;
            }
            window.addLast(now);
            return true;
        }
    }

    /** Current recorded hit count for the key (diagnostics and tests). */
    public int currentCount(String key) {
        Deque<Instant> window = hits.get(key);
        return window == null ? 0 : window.size();
    }
}
