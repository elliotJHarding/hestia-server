package com.harding.hestia.service.calendar;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Events from the household's calendars, merged. membersNotIncluded names members
 * whose calendars could not be read, for example because they did not link Google.
 */
public record HouseholdCalendar(LocalDate from, LocalDate to, List<Event> events, List<String> membersNotIncluded) {

    /**
     * members names every member whose calendars hold this event. An all-day event starts and ends at midnight of
     * its first and last day.
     */
    public record Event(String id, String title, OffsetDateTime start, OffsetDateTime end, boolean allDay, String location,
                        String calendar, List<String> members, boolean addedByHestia, boolean hasGuests, boolean repeats) {
    }
}
