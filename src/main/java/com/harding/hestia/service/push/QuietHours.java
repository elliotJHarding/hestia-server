package com.harding.hestia.service.push;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;

/** The night, when Hestia sends no notification that a member did not ask for. */
@Component
public class QuietHours {

    private final LocalTime from;
    private final LocalTime until;
    private final ZoneId zone;

    public QuietHours(@Value("${hestia.quiet-hours.from:22:00}") LocalTime from,
                      @Value("${hestia.quiet-hours.until:07:00}") LocalTime until,
                      @Value("${hestia.quiet-hours.zone:Europe/London}") ZoneId zone) {
        this.from = from;
        this.until = until;
        this.zone = zone;
    }

    /** The day that it is for the household. */
    public LocalDate dayAt(Instant at) {
        return at.atZone(zone).toLocalDate();
    }

    /** The time since the night of the same day ended. Negative while that night goes on. */
    public Duration sinceMorning(Instant at) {
        return Duration.between(until, at.atZone(zone).toLocalTime());
    }

    public boolean isQuiet(Instant at) {
        LocalTime time = at.atZone(zone).toLocalTime();
        return !time.isBefore(from) || time.isBefore(until);
    }
}
