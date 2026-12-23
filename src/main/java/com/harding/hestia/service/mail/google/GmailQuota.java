package com.harding.hestia.service.mail.google;

import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.harding.hestia.service.mail.MailLimitReachedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Keeps each inbox below Gmail's per-user rate limit: 6,000 quota units a minute (Cloud console, 2026-12-20).
 * A call that would go over the limit waits until older calls leave the one-minute window. If Gmail still refuses
 * with a rate-limit error, the call is tried again with exponential backoff, as Google's quota page says.
 * Why on the server: agents send searches in parallel, and an agent cannot see the units that a search costs.
 */
@Component
public class GmailQuota {

    /** Quota units for each Gmail call that Hestia makes (Gmail API quota page, 2026-12-20). */
    public static final int LIST_UNITS = 5;
    public static final int GET_FULL_UNITS = 60;
    public static final int GET_METADATA_UNITS = 20;
    public static final int GET_ATTACHMENT_UNITS = 20;
    public static final int HISTORY_UNITS = 2;
    public static final int PROFILE_UNITS = 1;

    private static final Logger log = LoggerFactory.getLogger(GmailQuota.class);
    private static final Duration WINDOW = Duration.ofMinutes(1);
    private static final int MAX_TRIES = 4;
    private static final Set<String> RATE_LIMIT_REASONS = Set.of("rateLimitExceeded", "userRateLimitExceeded");

    public interface Sleeper {
        void sleep(Duration duration) throws InterruptedException;
    }

    @FunctionalInterface
    public interface GmailCall<T> {
        T execute() throws IOException;
    }

    private record Use(Instant at, int units) {
    }

    private final int unitsPerMinute;
    private final Duration maxWait;
    private final Clock clock;
    private final Sleeper sleeper;
    private final Map<String, Deque<Use>> usesByInbox = new HashMap<>();

    @Autowired
    public GmailQuota(@Value("${hestia.mail.gmail-units-per-minute:5400}") int unitsPerMinute,
                      @Value("${hestia.mail.gmail-max-wait-seconds:50}") int maxWaitSeconds) {
        this(unitsPerMinute, Duration.ofSeconds(maxWaitSeconds), Clock.systemUTC(),
                duration -> Thread.sleep(duration.toMillis()));
    }

    GmailQuota(int unitsPerMinute, Duration maxWait, Clock clock, Sleeper sleeper) {
        this.unitsPerMinute = unitsPerMinute;
        this.maxWait = maxWait;
        this.clock = clock;
        this.sleeper = sleeper;
    }

    /** Makes one Gmail call for the inbox, after its units fit in the inbox's last minute. */
    public <T> T call(String inbox, int units, GmailCall<T> call) throws IOException {
        for (int tries = 1; ; tries++) {
            take(inbox, units);
            try {
                return call.execute();
            } catch (GoogleJsonResponseException e) {
                if (!isRateLimit(e) || tries == MAX_TRIES) {
                    throw e;
                }
                Duration backoff = Duration.ofSeconds(1L << tries)
                        .plusMillis(ThreadLocalRandom.current().nextInt(1_000));
                log.warn("Gmail refused a call for inbox {} with a rate limit. Try {} again in {}", inbox, tries, backoff);
                pause(backoff);
            }
        }
    }

    /** Waits until the units fit in the inbox's last minute, then counts them. */
    void take(String inbox, int units) {
        Instant waitUntil = clock.instant().plus(maxWait);
        while (true) {
            Duration wait;
            synchronized (usesByInbox) {
                Deque<Use> uses = usesByInbox.computeIfAbsent(inbox, key -> new ArrayDeque<>());
                Instant now = clock.instant();
                while (!uses.isEmpty() && !uses.peekFirst().at().plus(WINDOW).isAfter(now)) {
                    uses.removeFirst();
                }
                int used = uses.stream().mapToInt(Use::units).sum();
                if (used + units <= unitsPerMinute || uses.isEmpty()) {
                    uses.addLast(new Use(now, units));
                    return;
                }
                wait = Duration.between(now, freeAt(uses, used + units - unitsPerMinute));
            }
            if (clock.instant().plus(wait).isAfter(waitUntil)) {
                throw new MailLimitReachedException("Gmail allows only a few searches each minute, and this inbox "
                        + "used them. Wait one minute, then search again, one search at a time.");
            }
            pause(wait);
        }
    }

    /** When enough of the oldest uses leave the window to free the given units. */
    private static Instant freeAt(Deque<Use> uses, int unitsToFree) {
        int freed = 0;
        for (Use use : uses) {
            freed += use.units();
            if (freed >= unitsToFree) {
                return use.at().plus(WINDOW);
            }
        }
        return uses.peekLast().at().plus(WINDOW);
    }

    private void pause(Duration duration) {
        try {
            sleeper.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new MailLimitReachedException("The mail request stopped while it waited for Gmail.");
        }
    }

    private static boolean isRateLimit(GoogleJsonResponseException e) {
        if (e.getStatusCode() == 429) {
            return true;
        }
        return e.getStatusCode() == 403 && e.getDetails() != null && e.getDetails().getErrors() != null
                && e.getDetails().getErrors().stream().anyMatch(error -> RATE_LIMIT_REASONS.contains(error.getReason()));
    }
}
