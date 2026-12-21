package com.harding.hestia.service.calendar;

import com.harding.meals.dto.CalendarEventDto;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.AppUserRepository;
import com.harding.hestia.service.area.Households;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.*;

import static java.util.Comparator.comparing;

/** The household's calendar: the chosen calendars of every member, merged. For the app and the agent. */
@Service
public class HouseholdCalendarService {

    private static final Logger log = LoggerFactory.getLogger(HouseholdCalendarService.class);

    private final AppUserRepository memberRepository;
    private final CalendarService calendarService;
    private final Households households;

    public HouseholdCalendarService(AppUserRepository memberRepository, CalendarService calendarService,
                                    Households households) {
        this.memberRepository = memberRepository;
        this.calendarService = calendarService;
        this.households = households;
    }

    /**
     * Not transactional: it calls Google for each member.
     * An event in two members' calendars shows once, with both members.
     */
    public HouseholdCalendar events(UUID householdId, LocalDate from, LocalDate to) {
        Map<EventKey, List<String>> membersByEvent = new LinkedHashMap<>();
        Map<EventKey, CalendarEventDto> eventsByKey = new HashMap<>();
        List<String> membersNotIncluded = new ArrayList<>();

        for (AppUser member : memberRepository.findAllByFamilyGroup(households.get(householdId))) {
            Optional<List<CalendarEventDto>> events = eventsOf(member, from, to);
            if (events.isEmpty()) {
                membersNotIncluded.add(nameOf(member));
                continue;
            }
            for (CalendarEventDto event : events.get()) {
                EventKey key = new EventKey(event.getName(), event.getTime());
                eventsByKey.putIfAbsent(key, event);
                membersByEvent.computeIfAbsent(key, unused -> new ArrayList<>()).add(nameOf(member));
            }
        }

        List<HouseholdCalendar.Event> events = membersByEvent.entrySet().stream()
                .map(entry -> event(eventsByKey.get(entry.getKey()), entry.getValue()))
                .sorted(comparing(HouseholdCalendar.Event::start, Comparator.nullsLast(Comparator.naturalOrder())))
                .toList();
        return new HouseholdCalendar(from, to, events, membersNotIncluded);
    }

    private record EventKey(String title, OffsetDateTime start) {
    }

    private static HouseholdCalendar.Event event(CalendarEventDto event, List<String> members) {
        return new HouseholdCalendar.Event(event.getName(), event.getTime(), Boolean.TRUE.equals(event.getAllDay()), members);
    }

    private Optional<List<CalendarEventDto>> eventsOf(AppUser member, LocalDate from, LocalDate to) {
        if (!calendarService.isAuthorized(member)) {
            return Optional.empty();
        }
        try {
            return Optional.of(calendarService.findAllEvents(member, from, to));
        } catch (Exception e) {
            log.warn("Could not read the calendars of member {}", member.getId(), e);
            return Optional.empty();
        }
    }

    private static String nameOf(AppUser member) {
        return member.getPublicDetails() == null ? member.getEmail() : member.getPublicDetails().getName();
    }
}
