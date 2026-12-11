package com.applegend.seokkeobom.ai;

import com.applegend.seokkeobom.testsize.SmallTest;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.assertj.core.api.Assertions.assertThat;

@SmallTest
class KeyCheckLimiterSmallTest {
    /** 시각을 직접 움직이는 시계 */
    static class MovingClock extends Clock {
        Instant now = Instant.parse("2026-12-12T00:00:00Z");

        @Override public ZoneOffset getZone() { return ZoneOffset.UTC; }
        @Override public Clock withZone(java.time.ZoneId zone) { return this; }
        @Override public Instant instant() { return now; }
    }

    @Test
    void allowsTenPerMinuteThenBlocksUntilTheWindowPasses() {
        MovingClock clock = new MovingClock();
        KeyCheckLimiter limiter = new KeyCheckLimiter(clock);
        for (int i = 0; i < KeyCheckLimiter.MAX_PER_WINDOW; i++) {
            assertThat(limiter.tryAcquire(1L)).isTrue();
        }
        assertThat(limiter.tryAcquire(1L)).isFalse();
        assertThat(limiter.tryAcquire(2L)).isTrue();

        clock.now = clock.now.plus(KeyCheckLimiter.WINDOW).plusSeconds(1);
        assertThat(limiter.tryAcquire(1L)).isTrue();
    }
}
