package com.harding.hestia.service.mail.google;

import com.harding.hestia.service.mail.MailLimitReachedException;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GmailQuotaTest {

    private static final int LIMIT = 100;

    /** A clock that moves only when the quota sleeps, so each wait is exact. */
    private final MovingClock clock = new MovingClock();
    private final List<Duration> waits = new ArrayList<>();
    private final GmailQuota quota = new GmailQuota(LIMIT, Duration.ofSeconds(50), clock, duration -> {
        waits.add(duration);
        clock.move(duration);
    });

    @Test
    void callsInsideTheLimitDoNotWait() {
        quota.take("alex", 60);
        quota.take("alex", 40);

        assertThat(waits).isEmpty();
    }

    @Test
    void aCallOverTheLimitWaitsUntilTheOldestUseLeavesTheMinute() {
        quota.take("alex", 60);
        clock.move(Duration.ofSeconds(20));
        quota.take("alex", 40);

        quota.take("alex", 30);

        assertThat(waits).containsExactly(Duration.ofSeconds(40));
    }

    @Test
    void eachInboxHasItsOwnLimit() {
        quota.take("alex", 100);

        quota.take("sam", 100);

        assertThat(waits).isEmpty();
    }

    @Test
    void aCallThatMustWaitLongerThanTheMaximumTellsTheAgentToWait() {
        quota.take("alex", 100);
        clock.move(Duration.ofSeconds(5));

        assertThatThrownBy(() -> quota.take("alex", 10))
                .isInstanceOf(MailLimitReachedException.class)
                .hasMessageContaining("Wait one minute");
        assertThat(waits).isEmpty();
    }

    private static final class MovingClock extends Clock {
        private Instant now = Instant.parse("2026-12-20T12:00:00Z");

        void move(Duration duration) {
            now = now.plus(duration);
        }

        @Override
        public Instant instant() {
            return now;
        }

        @Override
        public ZoneOffset getZone() {
            return ZoneOffset.UTC;
        }

        @Override
        public Clock withZone(java.time.ZoneId zone) {
            return this;
        }
    }
}
