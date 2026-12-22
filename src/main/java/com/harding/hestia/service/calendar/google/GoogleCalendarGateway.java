package com.harding.hestia.service.calendar.google;

import com.google.api.client.auth.oauth2.Credential;
import com.google.api.client.auth.oauth2.TokenResponse;
import com.google.api.client.auth.oauth2.TokenResponseException;
import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.client.util.Data;
import com.google.api.client.util.DateTime;
import com.google.api.services.calendar.Calendar;
import com.google.api.services.calendar.CalendarRequest;
import com.google.api.services.calendar.model.CalendarListEntry;
import com.google.api.services.calendar.model.Event;
import com.google.api.services.calendar.model.EventDateTime;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.auth.google.GoogleAuthService;
import com.harding.hestia.service.calendar.CalendarGateway;
import com.harding.hestia.service.calendar.CalendarRefusedException;
import com.harding.hestia.service.calendar.EventTime;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Set;

import static com.harding.hestia.service.calendar.EventTime.ZONE;

/** Google Calendar through the member's Google token. Changes need the calendar.events scope. */
@Component
public class GoogleCalendarGateway implements CalendarGateway {

    private static final String PRIMARY = "primary";
    private static final Set<String> EDITOR_ROLES = Set.of("owner", "writer");
    private static final int MAX_EVENTS = 2500;

    private final GoogleAuthService googleAuthService;

    public GoogleCalendarGateway(GoogleAuthService googleAuthService) {
        this.googleAuthService = googleAuthService;
    }

    /** The id of an account's primary calendar is its email address. */
    @Override
    public String addressOf(TokenResponse grant) throws IOException {
        return execute(googleAuthService.getCalendarService(grant).calendars().get(PRIMARY)).getId();
    }

    @Override
    public List<CalendarInfo> calendarsOf(AppUser member) throws IOException {
        return execute(calendar(member).calendarList().list().setMaxResults(250)).getItems().stream()
                .map(GoogleCalendarGateway::info)
                .toList();
    }

    @Override
    public List<CalendarEvent> events(AppUser member, String calendarId, LocalDate from, LocalDate to) throws IOException {
        return execute(calendar(member).events().list(calendarId)
                .setTimeMin(startOf(from))
                .setTimeMax(startOf(to.plusDays(1)))
                .setSingleEvents(true)
                .setOrderBy("startTime")
                .setMaxResults(MAX_EVENTS)).getItems().stream()
                .filter(event -> event.getStart() != null)
                .map(event -> toEvent(calendarId, event))
                .toList();
    }

    @Override
    public CalendarEvent event(AppUser member, String calendarId, String eventId) throws IOException {
        Event event = execute(calendar(member).events().get(calendarId, eventId));
        if ("cancelled".equals(event.getStatus())) {
            throw new NoSuchElementException("This event is no longer in the calendar.");
        }
        return toEvent(calendarId, event);
    }

    @Override
    public CalendarEvent add(AppUser member, String calendarId, EventDetails details) throws IOException {
        return toEvent(calendarId, execute(calendar(member).events().insert(calendarId, toGoogle(details))));
    }

    @Override
    public CalendarEvent change(AppUser member, String calendarId, String eventId, EventDetails details) throws IOException {
        return toEvent(calendarId, execute(calendar(member).events().patch(calendarId, eventId, toGoogle(details))));
    }

    @Override
    public CalendarEvent move(AppUser member, String calendarId, String eventId, String toCalendarId) throws IOException {
        return toEvent(toCalendarId, execute(calendar(member).events().move(calendarId, eventId, toCalendarId)));
    }

    @Override
    public void cancel(AppUser member, String calendarId, String eventId) throws IOException {
        execute(calendar(member).events().delete(calendarId, eventId));
    }

    private Calendar calendar(AppUser member) throws IOException {
        try {
            Credential credential = googleAuthService.getCredential(member);
            if (credential == null) {
                throw CalendarRefusedException.grantTooNarrow(null);
            }
            return googleAuthService.getCalendarService(member);
        } catch (TokenResponseException e) {
            throw CalendarRefusedException.grantTooNarrow(e);
        }
    }

    private static <T> T execute(CalendarRequest<T> request) throws IOException {
        try {
            return request.execute();
        } catch (GoogleJsonResponseException e) {
            throw refusalOf(e);
        }
    }

    private static RuntimeException refusalOf(GoogleJsonResponseException e) throws IOException {
        return switch (e.getStatusCode()) {
            case 401 -> CalendarRefusedException.grantTooNarrow(e);
            case 403 -> isScopeMissing(e) ? CalendarRefusedException.grantTooNarrow(e)
                    : CalendarRefusedException.because("Google refused this: " + messageOf(e), e);
            case 400 -> CalendarRefusedException.because("Google refused this: " + messageOf(e), e);
            case 404, 410 -> new NoSuchElementException("This event or calendar is not there. List them again.");
            default -> throw e;
        };
    }

    /** Google gives the reason insufficientPermissions for a missing scope, and other reasons for a calendar's own rights. */
    private static boolean isScopeMissing(GoogleJsonResponseException e) {
        return e.getDetails() != null && e.getDetails().getErrors() != null
                && e.getDetails().getErrors().stream().anyMatch(error -> "insufficientPermissions".equals(error.getReason()));
    }

    private static String messageOf(GoogleJsonResponseException e) {
        return e.getDetails() == null ? e.getStatusMessage() : e.getDetails().getMessage();
    }

    private static CalendarInfo info(CalendarListEntry entry) {
        return new CalendarInfo(entry.getId(),
                entry.getSummaryOverride() == null ? entry.getSummary() : entry.getSummaryOverride(),
                entry.getDescription(),
                EDITOR_ROLES.contains(entry.getAccessRole()),
                "owner".equals(entry.getAccessRole()),
                new Look(GoogleColours.ofCalendar(entry.getBackgroundColor()), Boolean.TRUE.equals(entry.getSelected())));
    }

    static CalendarEvent toEvent(String calendarId, Event event) {
        String title = event.getSummary() == null ? "(no title)" : event.getSummary();
        boolean hasGuests = event.getAttendees() != null && !event.getAttendees().isEmpty()
                || Boolean.TRUE.equals(event.getAttendeesOmitted());
        boolean birthday = "birthday".equals(event.getEventType());
        String ownColour = GoogleColours.ofEvent(event.getColorId());
        return new CalendarEvent(calendarId, event.getId(),
                new EventDetails(title, timeOf(event), event.getLocation(), event.getDescription()),
                hasGuests, event.getRecurringEventId() != null || event.getRecurrence() != null,
                birthday, birthday && ownColour == null ? GoogleColours.BIRTHDAY : ownColour, event.getHtmlLink());
    }

    /** Google gives an all-day event the day after its last day as its end. */
    private static EventTime timeOf(Event event) {
        EventDateTime start = event.getStart();
        EventDateTime end = event.getEnd() == null ? start : event.getEnd();
        if (isSet(start.getDate())) {
            LocalDate first = LocalDate.parse(start.getDate().toStringRfc3339());
            LocalDate last = LocalDate.parse(end.getDate().toStringRfc3339()).minusDays(1);
            return EventTime.days(first, last.isBefore(first) ? first : last);
        }
        return EventTime.hours(localTime(start), localTime(end));
    }

    /** The Google library reads a JSON null as a special date, not as null. */
    private static boolean isSet(DateTime value) {
        return value != null && !Data.isNull(value);
    }

    /** A patch keeps the fields that it does not name, so an all-day event that gets a time must lose its date. */
    static Event toGoogle(EventDetails details) {
        EventTime time = details.time();
        return new Event()
                .setSummary(details.title())
                .setLocation(details.location())
                .setDescription(details.notes())
                .setStart(time.allDay() ? day(time.firstDay()) : hour(time.start()))
                .setEnd(time.allDay() ? day(time.lastDay().plusDays(1)) : hour(time.end()));
    }

    private static EventDateTime day(LocalDate day) {
        return new EventDateTime().setDate(new DateTime(day.toString())).setDateTime(Data.NULL_DATE_TIME);
    }

    private static EventDateTime hour(LocalDateTime time) {
        return new EventDateTime()
                .setDateTime(DateTime.parseRfc3339(time.atZone(ZONE).toInstant().toString()))
                .setTimeZone(ZONE.getId())
                .setDate(Data.NULL_DATE_TIME);
    }

    private static LocalDateTime localTime(EventDateTime time) {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(time.getDateTime().getValue()), ZONE);
    }

    private static DateTime startOf(LocalDate day) {
        return new DateTime(day.atStartOfDay(ZONE).toInstant().toEpochMilli());
    }
}
