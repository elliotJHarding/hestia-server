package com.harding.hestia.service.calendar;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * The household's events in the next days, as one member sees them. membersNotIncluded names members whose calendars
 * could not be read.
 */
public record ComingUp(List<Event> events, List<String> membersNotIncluded) {

    /**
     * notable: worth knowing about, so it shows without a look at every event. hidden: the member hid this title.
     * An all-day event starts and ends at midnight of its first and last day. clashesWith: the title of an event at the
     * same time, or null.
     */
    public record Event(String id, String title, OffsetDateTime start, OffsetDateTime end, boolean allDay, String location,
                        String notes, List<Source> calendars, boolean addedByHestia, boolean notable, boolean hidden,
                        String clashesWith, String link) {
    }

    /** A calendar that holds the event. colour: as #rrggbb, or null when the member cannot see the calendar in Google. */
    public record Source(String name, String colour) {
    }
}
