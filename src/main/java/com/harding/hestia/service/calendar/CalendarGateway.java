package com.harding.hestia.service.calendar;

import com.google.api.client.auth.oauth2.TokenResponse;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.util.DigestUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;

/**
 * A member's calendars at their calendar provider: lists them, and reads and writes their events. A calendar or an
 * event that is not there is a NoSuchElementException. See {@link CalendarRefusedException} for a refusal.
 */
public interface CalendarGateway {

    /**
     * canEdit: the member may change the calendar's events. owned: it is the member's own, not shared with them.
     * look: how the member sees it in their calendar app.
     */
    record CalendarInfo(String id, String name, String description, boolean canEdit, boolean owned, Look look) {
    }

    /** colour: as #rrggbb, in the shade that the member's calendar app shows. shown: the member did not turn the calendar off. */
    record Look(String colour, boolean shown) {
    }

    /** What an event says. A null location or notes means none. */
    record EventDetails(String title, EventTime time, String location, String notes) {

        /** Changes when a member edits the event. */
        public String fingerprint() {
            String content = String.join("\n", title, String.valueOf(time), Objects.toString(location, ""), Objects.toString(notes, ""));
            return DigestUtils.md5DigestAsHex(content.getBytes(StandardCharsets.UTF_8));
        }
    }

    /**
     * repeats: it is one day of a repeating event, and a change applies to that day only.
     * colour: the event's own colour, null when it has its calendar's. link: opens it in the calendar app, or null.
     */
    record CalendarEvent(String calendarId, String id, EventDetails details, boolean hasGuests, boolean repeats,
                         boolean birthday, String colour, String link) {
    }

    /** The account that the grant opens, before the grant is stored. */
    String addressOf(TokenResponse grant) throws IOException;

    List<CalendarInfo> calendarsOf(AppUser member) throws IOException;

    /** The events of the days from first to last, by start. */
    List<CalendarEvent> events(AppUser member, String calendarId, LocalDate from, LocalDate to) throws IOException;

    CalendarEvent event(AppUser member, String calendarId, String eventId) throws IOException;

    CalendarEvent add(AppUser member, String calendarId, EventDetails details) throws IOException;

    CalendarEvent change(AppUser member, String calendarId, String eventId, EventDetails details) throws IOException;

    CalendarEvent move(AppUser member, String calendarId, String eventId, String toCalendarId) throws IOException;

    void cancel(AppUser member, String calendarId, String eventId) throws IOException;
}
