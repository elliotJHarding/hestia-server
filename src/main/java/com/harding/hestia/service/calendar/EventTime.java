package com.harding.hestia.service.calendar;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.Duration;
import java.time.format.DateTimeParseException;

/** When an event is, in the household's time. An all-day event starts and ends at midnight of its first and last day. */
public record EventTime(boolean allDay, LocalDateTime start, LocalDateTime end) {

    public static final ZoneId ZONE = ZoneId.of("Europe/London");

    public EventTime {
        if (end.isBefore(start)) {
            throw new IllegalArgumentException("The event ends (%s) before it starts (%s).".formatted(end, start));
        }
    }

    public static EventTime days(LocalDate first, LocalDate last) {
        return new EventTime(true, first.atStartOfDay(), last.atStartOfDay());
    }

    public static EventTime hours(LocalDateTime start, LocalDateTime end) {
        return new EventTime(false, start, end);
    }

    /**
     * A time as the agent gives it: a day for an all-day event, else a local date-time. With no end, the event keeps
     * its length, and a new event takes one hour or one day. current is null for a new event.
     */
    public static EventTime parse(String start, String end, EventTime current) {
        if (start == null) {
            throw new IllegalArgumentException("start is required to set the time.");
        }
        boolean allDay = !start.contains("T");
        if (end != null && end.contains("T") == allDay) {
            throw new IllegalArgumentException("start and end must both be days, or both be date-times.");
        }
        LocalDateTime from = parse(start);
        if (end != null) {
            return new EventTime(allDay, from, parse(end));
        }
        Duration length = current != null && current.allDay == allDay ? Duration.between(current.start, current.end)
                : allDay ? Duration.ZERO : Duration.ofHours(1);
        return new EventTime(allDay, from, from.plus(length));
    }

    private static LocalDateTime parse(String value) {
        try {
            return value.contains("T") ? LocalDateTime.parse(value) : LocalDate.parse(value).atStartOfDay();
        } catch (DateTimeParseException e) {
            throw new IllegalArgumentException("'%s' must be a day like 2026-12-16, or a local time like 2026-12-16T15:30.".formatted(value));
        }
    }

    public LocalDate firstDay() {
        return start.toLocalDate();
    }

    public LocalDate lastDay() {
        return end.toLocalDate();
    }

    /** All-day events never clash: many are only reminders. */
    public boolean clashesWith(EventTime other) {
        return !allDay && !other.allDay && start.isBefore(other.end) && other.start.isBefore(end);
    }
}
