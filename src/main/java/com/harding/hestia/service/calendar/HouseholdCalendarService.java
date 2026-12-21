package com.harding.hestia.service.calendar;

import com.harding.hestia.repository.HestiaEventRepository;
import com.harding.hestia.service.calendar.CalendarGateway.CalendarEvent;
import com.harding.hestia.service.calendar.HouseholdCalendars.Found;
import com.harding.hestia.service.calendar.HouseholdCalendars.HouseholdCalendarEntry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.*;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.harding.hestia.service.calendar.EventTime.ZONE;
import static java.util.Comparator.comparing;

/** The household's calendar: the calendars that Hestia reads, merged. For the app and the agent. */
@Service
public class HouseholdCalendarService {

    private static final Logger log = LoggerFactory.getLogger(HouseholdCalendarService.class);

    private final HouseholdCalendars calendars;
    private final CalendarGateway gateway;
    private final HestiaEventRepository hestiaEvents;

    public HouseholdCalendarService(HouseholdCalendars calendars, CalendarGateway gateway, HestiaEventRepository hestiaEvents) {
        this.calendars = calendars;
        this.gateway = gateway;
        this.hestiaEvents = hestiaEvents;
    }

    /** Every event that touches the days. The same event in two calendars shows once, with the members of both. */
    public HouseholdCalendar events(UUID householdId, LocalDate from, LocalDate to) {
        Found found = calendars.find(householdId);
        return merged(householdId, found.calendars().stream().filter(HouseholdCalendarEntry::isRead).toList(),
                from, to, found.membersNotIncluded());
    }

    /** One calendar's events, also before Hestia knows what the calendar is for. */
    public HouseholdCalendar eventsOf(UUID householdId, String calendarId, LocalDate from, LocalDate to) {
        HouseholdCalendarEntry calendar = calendars.find(householdId).get(calendarId);
        if (calendar.isIgnored()) {
            throw new IllegalArgumentException("A member asked Hestia not to read %s.".formatted(calendar.name()));
        }
        return merged(householdId, List.of(calendar), from, to, List.of());
    }

    /** As {@link #events}, with an all-day event of several days on each of its days. */
    public HouseholdCalendar dayByDay(UUID householdId, LocalDate from, LocalDate to) {
        HouseholdCalendar calendar = events(householdId, from, to);
        List<HouseholdCalendar.Event> events = calendar.events().stream()
                .flatMap(event -> event.allDay() ? onEachDay(event, from, to) : Stream.of(event))
                .sorted(comparing(HouseholdCalendar.Event::start))
                .toList();
        return new HouseholdCalendar(from, to, events, calendar.membersNotIncluded());
    }

    private static Stream<HouseholdCalendar.Event> onEachDay(HouseholdCalendar.Event event, LocalDate from, LocalDate to) {
        LocalDate first = event.start().toLocalDate();
        LocalDate last = event.end().toLocalDate();
        return first.datesUntil(last.plusDays(1))
                .filter(day -> !day.isBefore(from) && !day.isAfter(to))
                .map(day -> new HouseholdCalendar.Event(event.id(), event.title(), at(day.atStartOfDay()), at(day.atStartOfDay()), true,
                        event.location(), event.calendar(), event.members(), event.addedByHestia(), event.hasGuests(), event.repeats()));
    }

    private record SameEvent(String title, EventTime time) {
    }

    private record Merged(CalendarEvent event, HouseholdCalendarEntry calendar, Set<String> members) {
    }

    private HouseholdCalendar merged(UUID householdId, List<HouseholdCalendarEntry> read, LocalDate from, LocalDate to,
                                     List<String> membersNotIncluded) {
        Map<SameEvent, Merged> events = new LinkedHashMap<>();
        Set<String> notIncluded = new LinkedHashSet<>(membersNotIncluded);
        for (HouseholdCalendarEntry calendar : read) {
            try {
                for (CalendarEvent event : gateway.events(calendar.reader(), calendar.id(), from, to)) {
                    events.computeIfAbsent(new SameEvent(event.details().title(), event.details().time()),
                            same -> new Merged(event, calendar, new LinkedHashSet<>())).members().addAll(calendar.readFor());
                }
            } catch (IOException | RuntimeException e) {
                log.warn("Could not read a calendar of member {}", calendar.reader().getId(), e);
                notIncluded.addAll(calendar.readFor());
            }
        }
        Set<EventRef> addedByHestia = hestiaEvents.findAllByHousehold_Uuid(householdId).stream()
                .map(event -> new EventRef(event.getCalendarId(), event.getEventId()))
                .collect(Collectors.toSet());
        return new HouseholdCalendar(from, to, events.values().stream()
                .map(merged -> toDto(merged, addedByHestia))
                .sorted(comparing(HouseholdCalendar.Event::start))
                .toList(), List.copyOf(notIncluded));
    }

    private static HouseholdCalendar.Event toDto(Merged merged, Set<EventRef> addedByHestia) {
        CalendarEvent event = merged.event();
        EventTime time = event.details().time();
        EventRef ref = EventRef.of(event);
        return new HouseholdCalendar.Event(ref.toString(), event.details().title(), at(time.start()), at(time.end()), time.allDay(),
                event.details().location(), merged.calendar().name(), List.copyOf(merged.members()), addedByHestia.contains(ref),
                event.hasGuests(), event.repeats());
    }

    private static OffsetDateTime at(LocalDateTime time) {
        return time.atZone(ZONE).toOffsetDateTime();
    }
}
