package com.harding.hestia.service.calendar;

import com.harding.hestia.entity.calendar.HiddenEventTitle;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.HestiaEventRepository;
import com.harding.hestia.repository.HiddenEventTitleRepository;
import com.harding.hestia.service.calendar.CalendarGateway.CalendarEvent;
import com.harding.hestia.service.calendar.CalendarGateway.Look;
import com.harding.hestia.service.calendar.HouseholdCalendars.HouseholdCalendarEntry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

import static java.util.Comparator.comparing;

/**
 * What is coming up for a member: the events that are not routine. Google Calendar already shows everything, so a
 * repeating event is not notable, and a calendar that the member turned off there does not show here.
 */
@Service
public class ComingUpService {

    static final int DAYS = 14;

    private static final Logger log = LoggerFactory.getLogger(ComingUpService.class);
    /** Google gives this start to the id of a family group's shared calendar. */
    private static final String FAMILY_CALENDAR = "family";
    /** Google's own calendars of public holidays have ids like "en.uk#holiday@group.v.calendar.google.com". */
    private static final String PUBLIC_HOLIDAYS = "#holiday@";

    private final HouseholdCalendars calendars;
    private final CalendarGateway gateway;
    private final HestiaEventRepository hestiaEvents;
    private final HiddenEventTitleRepository hiddenTitles;

    public ComingUpService(HouseholdCalendars calendars, CalendarGateway gateway, HestiaEventRepository hestiaEvents,
                           HiddenEventTitleRepository hiddenTitles) {
        this.calendars = calendars;
        this.gateway = gateway;
        this.hestiaEvents = hestiaEvents;
        this.hiddenTitles = hiddenTitles;
    }

    private record SameEvent(String title, EventTime time) {
    }

    /** One event, and every calendar that holds it. */
    private record Found(CalendarEvent event, List<HouseholdCalendarEntry> in) {
        String title() {
            return event.details().title();
        }

        EventTime time() {
            return event.details().time();
        }

        /** Only one person's time, or the family's: two members can each have an event at the same time. */
        boolean clashesWith(Found other) {
            return this != other && time().clashesWith(other.time())
                    && (isFamily() || other.isFamily() || in.stream().anyMatch(other.in::contains));
        }

        /** Everyone knows the public holidays, and a repeating event is routine. A birthday repeats, but is easy to forget. */
        boolean isNotable() {
            return event.birthday() || !event.repeats() && in.stream().noneMatch(calendar -> calendar.id().contains(PUBLIC_HOLIDAYS));
        }

        private boolean isFamily() {
            return in.stream().anyMatch(calendar -> calendar.id().startsWith(FAMILY_CALENDAR));
        }
    }

    public ComingUp comingUp(AppUser member, UUID householdId, LocalDateTime now) {
        LocalDate today = now.toLocalDate();
        LocalDate last = today.plusDays(DAYS - 1L);
        HouseholdCalendars.Found household = calendars.find(householdId);
        Set<String> notIncluded = new LinkedHashSet<>(household.membersNotIncluded());
        Map<SameEvent, Found> found = new LinkedHashMap<>();
        for (HouseholdCalendarEntry calendar : household.calendars()) {
            if (isShownTo(member, calendar)) {
                for (CalendarEvent event : read(calendar, today, last, notIncluded)) {
                    found.computeIfAbsent(new SameEvent(event.details().title(), event.details().time()),
                            same -> new Found(event, new ArrayList<>())).in().add(calendar);
                }
            }
        }
        List<Found> ahead = found.values().stream().filter(event -> isAhead(event.time(), now, last)).toList();
        Set<EventRef> addedByHestia = hestiaEvents.findAllByHousehold_Uuid(householdId).stream()
                .map(event -> new EventRef(event.getCalendarId(), event.getEventId())).collect(Collectors.toSet());
        Set<String> hidden = hiddenTitles.findAllByMember(member).stream().map(HiddenEventTitle::getTitle).collect(Collectors.toSet());
        return new ComingUp(ahead.stream()
                .sorted(comparing(event -> event.time().start()))
                .map(event -> toDto(event, member, ahead, addedByHestia, hidden))
                .toList(), List.copyOf(notIncluded));
    }

    @Transactional
    public void hide(AppUser member, String title) {
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("title is required.");
        }
        if (!hiddenTitles.existsByMemberAndTitle(member, title)) {
            hiddenTitles.save(new HiddenEventTitle(member, title));
        }
    }

    @Transactional
    public void show(AppUser member, String title) {
        hiddenTitles.deleteAllByMemberAndTitle(member, title);
    }

    /** The member's own choice in Google decides. Another member's calendar shows as it does for the household. */
    private static boolean isShownTo(AppUser member, HouseholdCalendarEntry calendar) {
        return !calendar.isIgnored() && calendar.lookFor(member).map(Look::shown).orElseGet(calendar::isRead);
    }

    private List<CalendarEvent> read(HouseholdCalendarEntry calendar, LocalDate from, LocalDate to, Set<String> notIncluded) {
        try {
            return gateway.events(calendar.reader(), calendar.id(), from, to);
        } catch (IOException | RuntimeException e) {
            log.warn("Could not read a calendar of member {}", calendar.reader().getId(), e);
            notIncluded.addAll(calendar.readFor());
            return List.of();
        }
    }

    /** Not over yet. A long one that is already going on, such as a year of leave, is not something that comes up. */
    private static boolean isAhead(EventTime time, LocalDateTime now, LocalDate last) {
        boolean over = time.allDay() ? time.lastDay().isBefore(now.toLocalDate()) : !time.end().isAfter(now);
        boolean background = time.firstDay().isBefore(now.toLocalDate()) && time.lastDay().isAfter(last);
        return !over && !background;
    }

    private static ComingUp.Event toDto(Found found, AppUser member, List<Found> ahead, Set<EventRef> addedByHestia, Set<String> hidden) {
        CalendarEvent event = found.event();
        EventRef ref = EventRef.of(event);
        boolean isHidden = hidden.contains(found.title());
        return new ComingUp.Event(ref.toString(), found.title(),
                found.time().start().atZone(EventTime.ZONE).toOffsetDateTime(), found.time().end().atZone(EventTime.ZONE).toOffsetDateTime(),
                found.time().allDay(), event.details().location(), event.details().notes(),
                found.in().stream().map(calendar -> new ComingUp.Source(nameOf(calendar), colourOf(event, calendar, member))).toList(),
                addedByHestia.contains(ref), !isHidden && found.isNotable(), isHidden,
                ahead.stream().filter(found::clashesWith).findFirst().map(Found::title).orElse(null), event.link());
    }

    /** Google names a member's main calendar with their email address. Their own name is clearer. */
    private static String nameOf(HouseholdCalendarEntry calendar) {
        boolean isAddress = calendar.name().equals(calendar.id());
        return isAddress && !calendar.owners().isEmpty() ? calendar.owners().getFirst() : calendar.name();
    }

    private static String colourOf(CalendarEvent event, HouseholdCalendarEntry calendar, AppUser member) {
        return event.colour() != null ? event.colour() : calendar.lookFor(member).map(Look::colour).orElse(null);
    }
}
