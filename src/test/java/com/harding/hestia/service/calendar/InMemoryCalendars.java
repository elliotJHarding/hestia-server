package com.harding.hestia.service.calendar;

import com.google.api.client.auth.oauth2.TokenResponse;
import com.harding.hestia.entity.user.AppUser;

import java.time.LocalDate;
import java.util.*;

/** Google Calendar in a test: each member's calendars, and the events in them. */
public class InMemoryCalendars implements CalendarGateway {

    private final Map<Long, List<CalendarInfo>> calendarsByMember = new HashMap<>();
    private final Map<String, Map<String, CalendarEvent>> eventsByCalendar = new HashMap<>();
    private int lastId;

    public void clear() {
        calendarsByMember.clear();
        eventsByCalendar.clear();
    }

    public void share(AppUser member, CalendarInfo calendar) {
        calendarsByMember.computeIfAbsent(member.getId(), id -> new ArrayList<>()).add(calendar);
    }

    /** A member puts an event in the calendar, not through Hestia. Gives its id for the agent. */
    public String put(String calendarId, EventDetails details, boolean hasGuests) {
        CalendarEvent event = new CalendarEvent(calendarId, "event-" + ++lastId, details, hasGuests, false, false, null, null);
        return store(event);
    }

    /** A member edits an event in Google Calendar. */
    public void edit(String id, EventDetails details) {
        CalendarEvent event = get(EventRef.parse(id));
        store(new CalendarEvent(event.calendarId(), event.id(), details, event.hasGuests(), event.repeats(), event.birthday(), event.colour(), event.link()));
    }

    public Optional<EventDetails> find(String id) {
        EventRef ref = EventRef.parse(id);
        return Optional.ofNullable(in(ref.calendarId()).get(ref.eventId())).map(CalendarEvent::details);
    }

    public List<String> titlesIn(String calendarId) {
        return in(calendarId).values().stream().map(event -> event.details().title()).toList();
    }

    @Override
    public String addressOf(TokenResponse grant) {
        throw new UnsupportedOperationException();
    }

    @Override
    public List<CalendarInfo> calendarsOf(AppUser member) {
        return calendarsByMember.getOrDefault(member.getId(), List.of());
    }

    @Override
    public List<CalendarEvent> events(AppUser member, String calendarId, LocalDate from, LocalDate to) {
        return in(calendarId).values().stream()
                .filter(event -> !event.details().time().lastDay().isBefore(from) && !event.details().time().firstDay().isAfter(to))
                .toList();
    }

    @Override
    public CalendarEvent event(AppUser member, String calendarId, String eventId) {
        return get(new EventRef(calendarId, eventId));
    }

    @Override
    public CalendarEvent add(AppUser member, String calendarId, EventDetails details) {
        return get(EventRef.parse(put(calendarId, details, false)));
    }

    @Override
    public CalendarEvent change(AppUser member, String calendarId, String eventId, EventDetails details) {
        edit(new EventRef(calendarId, eventId).toString(), details);
        return event(member, calendarId, eventId);
    }

    @Override
    public CalendarEvent move(AppUser member, String calendarId, String eventId, String toCalendarId) {
        CalendarEvent event = event(member, calendarId, eventId);
        cancel(member, calendarId, eventId);
        store(new CalendarEvent(toCalendarId, eventId, event.details(), event.hasGuests(), event.repeats(), event.birthday(), event.colour(), event.link()));
        return event(member, toCalendarId, eventId);
    }

    @Override
    public void cancel(AppUser member, String calendarId, String eventId) {
        in(calendarId).remove(eventId);
    }

    private String store(CalendarEvent event) {
        in(event.calendarId()).put(event.id(), event);
        return EventRef.of(event).toString();
    }

    private CalendarEvent get(EventRef ref) {
        return Optional.ofNullable(in(ref.calendarId()).get(ref.eventId())).orElseThrow(() -> new NoSuchElementException("No such event"));
    }

    private Map<String, CalendarEvent> in(String calendarId) {
        return eventsByCalendar.computeIfAbsent(calendarId, id -> new LinkedHashMap<>());
    }
}
