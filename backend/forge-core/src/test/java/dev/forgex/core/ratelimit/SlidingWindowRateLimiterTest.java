package dev.forgex.core.ratelimit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import org.junit.jupiter.api.Test;

class SlidingWindowRateLimiterTest {

    private static final Instant BASE = Instant.parse("2026-12-08T00:00:00Z");

    @Test
    void allowsUpToCapacityAndRejectsBeyondIt() {
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(3, 60_000);
        assertThat(limiter.tryAcquire("client", BASE)).isTrue();
        assertThat(limiter.tryAcquire("client", BASE.plusSeconds(1))).isTrue();
        assertThat(limiter.tryAcquire("client", BASE.plusSeconds(2))).isTrue();
        assertThat(limiter.tryAcquire("client", BASE.plusSeconds(3))).isFalse();
        assertThat(limiter.currentCount("client")).isEqualTo(3);
    }

    @Test
    void windowsSlideIndependentlyPerKey() {
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(1, 60_000);
        assertThat(limiter.tryAcquire("a", BASE)).isTrue();
        assertThat(limiter.tryAcquire("a", BASE.plusSeconds(1))).isFalse();
        assertThat(limiter.tryAcquire("b", BASE.plusSeconds(2))).isTrue();
    }

    @Test
    void slotsExpireAfterTheWindowPasses() {
        SlidingWindowRateLimiter limiter = new SlidingWindowRateLimiter(2, 60_000);
        assertThat(limiter.tryAcquire("client", BASE)).isTrue();
        assertThat(limiter.tryAcquire("client", BASE.plusSeconds(10))).isTrue();
        // At +61s the first hit has left the window; one slot is free again.
        assertThat(limiter.tryAcquire("client", BASE.plusSeconds(61))).isTrue();
        assertThat(limiter.tryAcquire("client", BASE.plusSeconds(61))).isFalse();
    }

    @Test
    void rejectsInvalidConfiguration() {
        assertThatThrownBy(() -> new SlidingWindowRateLimiter(0, 1000)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> new SlidingWindowRateLimiter(5, 0)).isInstanceOf(IllegalArgumentException.class);
    }
}
