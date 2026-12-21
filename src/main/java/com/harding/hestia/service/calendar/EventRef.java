package com.harding.hestia.service.calendar;

import com.harding.hestia.service.calendar.CalendarGateway.CalendarEvent;

/** An event's id for the agent. Google's event ids are unique in one calendar only. */
record EventRef(String calendarId, String eventId) {

    private static final String SEPARATOR = "::";

    static EventRef of(CalendarEvent event) {
        return new EventRef(event.calendarId(), event.id());
    }

    static EventRef parse(String id) {
        int at = id == null ? -1 : id.indexOf(SEPARATOR);
        if (at < 1) {
            throw new IllegalArgumentException("id must be an event id from get_calendar_events, not '%s'.".formatted(id));
        }
        return new EventRef(id.substring(0, at), id.substring(at + SEPARATOR.length()));
    }

    @Override
    public String toString() {
        return calendarId + SEPARATOR + eventId;
    }
}
