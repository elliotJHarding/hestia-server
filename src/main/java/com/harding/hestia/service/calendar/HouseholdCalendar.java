package com.harding.hestia.service.calendar;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Events from the calendars that each member chose, merged. membersNotIncluded names members
 * whose calendars could not be read, for example because they did not link Google.
 */
public record HouseholdCalendar(LocalDate from, LocalDate to, List<Event> events, List<String> membersNotIncluded) {

    /** members names every member whose calendars hold this event. */
    public record Event(String title, OffsetDateTime start, boolean allDay, List<String> members) {
    }
}
