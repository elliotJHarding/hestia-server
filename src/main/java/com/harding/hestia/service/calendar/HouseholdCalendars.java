package com.harding.hestia.service.calendar;

import com.harding.hestia.entity.calendar.CalendarConnection;
import com.harding.hestia.entity.calendar.CalendarNote;
import com.harding.hestia.entity.user.ActiveCalendar;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.AccessTokenRepository;
import com.harding.hestia.repository.ActiveCalendarRepository;
import com.harding.hestia.repository.AppUserRepository;
import com.harding.hestia.repository.CalendarConnectionRepository;
import com.harding.hestia.repository.CalendarNoteRepository;
import com.harding.hestia.service.area.Households;
import com.harding.hestia.service.calendar.CalendarGateway.CalendarInfo;
import com.harding.hestia.service.calendar.CalendarGateway.Look;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.time.Instant;
import java.util.*;
import java.util.stream.Collectors;

/**
 * The Google calendars that the household's members can see, what each is for, and which member opens it. A calendar
 * that members share is one calendar here. Not transactional, except for the notes: it calls Google for each member.
 */
@Service
public class HouseholdCalendars {

    private static final int MAX_PURPOSE = 500;
    private static final Logger log = LoggerFactory.getLogger(HouseholdCalendars.class);

    private final AppUserRepository members;
    private final Households households;
    private final AccessTokenRepository grants;
    private final ActiveCalendarRepository activeCalendars;
    private final CalendarConnectionRepository connections;
    private final CalendarNoteRepository notes;
    private final CalendarGateway gateway;

    public HouseholdCalendars(AppUserRepository members, Households households, AccessTokenRepository grants,
                              ActiveCalendarRepository activeCalendars, CalendarConnectionRepository connections,
                              CalendarNoteRepository notes, CalendarGateway gateway) {
        this.members = members;
        this.households = households;
        this.grants = grants;
        this.activeCalendars = activeCalendars;
        this.connections = connections;
        this.notes = notes;
        this.gateway = gateway;
    }

    /** How one member sees a calendar. managed: the member lets Hestia manage events. chosen: they chose to show it. */
    private record Access(AppUser member, CalendarInfo info, boolean managed, boolean chosen) {
        boolean canWrite() {
            return managed && info.canEdit();
        }
    }

    /** note is null until the agent works out what the calendar is for. */
    public static final class HouseholdCalendarEntry {
        private final List<Access> accesses = new ArrayList<>();
        private final CalendarNote note;

        private HouseholdCalendarEntry(CalendarNote note) {
            this.note = note;
        }

        public String id() {
            return accesses.getFirst().info().id();
        }

        /** The owner's name for it, else the first member's. */
        public String name() {
            return accesses.stream().filter(access -> access.info().owned()).findFirst().orElse(accesses.getFirst()).info().name();
        }

        public String description() {
            return accesses.getFirst().info().description();
        }

        public Optional<CalendarNote> note() {
            return Optional.ofNullable(note);
        }

        public boolean isIgnored() {
            return note != null && note.getUse() == CalendarNote.Use.IGNORED;
        }

        /** Before the first look, Hestia reads only the calendars that a member chose. */
        boolean isRead() {
            return note == null ? accesses.stream().anyMatch(Access::chosen) : !isIgnored();
        }

        /** What Hestia does with it now, or empty while nobody decided. */
        public Optional<CalendarNote.Use> use() {
            return note().map(CalendarNote::getUse).or(() -> isRead() ? Optional.of(CalendarNote.Use.READ_ONLY) : Optional.empty());
        }

        public List<String> owners() {
            return accesses.stream().filter(access -> access.info().owned()).map(access -> nameOf(access.member())).toList();
        }

        /** Whose events these are, for the calendar on screen. */
        List<String> readFor() {
            return accesses.stream().filter(access -> note != null || access.chosen())
                    .map(access -> nameOf(access.member())).toList();
        }

        /** How the member sees it, or empty when they cannot. */
        public Optional<Look> lookFor(AppUser member) {
            return accesses.stream().filter(access -> access.member().getId().equals(member.getId())).findFirst()
                    .map(access -> access.info().look());
        }

        public boolean isEditable() {
            return accesses.stream().anyMatch(Access::canWrite);
        }

        AppUser reader() {
            return accesses.getFirst().member();
        }

        /** The members who can change its events, its owner first. */
        List<AppUser> writers() {
            return accesses.stream().filter(Access::canWrite)
                    .sorted(Comparator.comparing(access -> !access.info().owned()))
                    .map(Access::member).toList();
        }
    }

    /** membersNotIncluded: members whose calendars could not be read, for example because they did not link Google. */
    public record Found(List<HouseholdCalendarEntry> calendars, List<String> membersNotIncluded) {

        public HouseholdCalendarEntry get(String calendarId) {
            return calendars.stream().filter(calendar -> calendar.id().equals(calendarId)).findFirst()
                    .orElseThrow(() -> new NoSuchElementException("No calendar has the id '%s'. Use an id from list_calendars.".formatted(calendarId)));
        }

        /** The calendars that the member sees in their own calendar app. */
        public Found seenBy(AppUser member) {
            return new Found(calendars.stream().filter(calendar -> calendar.lookFor(member).isPresent()).toList(), membersNotIncluded);
        }

        /** A calendar that Hestia may add events to, and change events in. */
        public HouseholdCalendarEntry writable(String calendarId) {
            HouseholdCalendarEntry calendar = get(calendarId);
            if (calendar.note().isEmpty()) {
                throw new IllegalArgumentException("Nobody worked out yet what %s is for. Save a note about it first.".formatted(calendar.name()));
            }
            if (calendar.note().get().getUse() != CalendarNote.Use.EVENTS) {
                throw new IllegalArgumentException("Hestia does not change events in %s.".formatted(calendar.name()));
            }
            if (!calendar.isEditable()) {
                throw new IllegalArgumentException("No member who can edit %s lets Hestia manage events. They can connect the calendar in Household."
                        .formatted(calendar.name()));
            }
            return calendar;
        }
    }

    public Found find(UUID householdId) {
        Map<String, CalendarNote> notesById = notes.findAllByHousehold_Uuid(householdId).stream()
                .collect(Collectors.toMap(CalendarNote::getCalendarId, note -> note));
        Map<String, HouseholdCalendarEntry> calendars = new LinkedHashMap<>();
        List<String> notIncluded = new ArrayList<>();
        for (AppUser member : members.findAllByFamilyGroup(households.get(householdId))) {
            Optional<List<CalendarInfo>> found = calendarsOf(member);
            if (found.isEmpty()) {
                notIncluded.add(nameOf(member));
                continue;
            }
            boolean managed = connections.findByMember(member).isPresent();
            Set<String> chosen = activeCalendars.findByUser(member).stream().map(ActiveCalendar::getCalendarId).collect(Collectors.toSet());
            for (CalendarInfo info : found.get()) {
                calendars.computeIfAbsent(info.id(), id -> new HouseholdCalendarEntry(notesById.get(id)))
                        .accesses.add(new Access(member, info, managed, chosen.contains(info.id())));
            }
        }
        return new Found(List.copyOf(calendars.values()), notIncluded);
    }

    private Optional<List<CalendarInfo>> calendarsOf(AppUser member) {
        if (!grants.existsById(member.getEmail())) {
            return Optional.empty();
        }
        try {
            return Optional.of(gateway.calendarsOf(member));
        } catch (IOException | RuntimeException e) {
            log.warn("Could not read the calendars of member {}", member.getId(), e);
            return Optional.empty();
        }
    }

    public boolean isManagedBy(AppUser member) {
        return connections.findByMember(member).isPresent() && grants.existsById(member.getEmail());
    }

    public void connected(AppUser member) {
        if (connections.findByMember(member).isEmpty()) {
            connections.save(new CalendarConnection(member, Instant.now()));
        }
    }

    /**
     * What a calendar is for. What the agent infers never replaces what a member said. It only adds the purpose when
     * the member left that out.
     */
    @Transactional
    public CalendarNote saveNote(UUID householdId, HouseholdCalendarEntry calendar, String purpose, CalendarNote.Use use,
                                 boolean saidByMember) {
        if (purpose == null || use == null) {
            throw new IllegalArgumentException("purpose and use are required.");
        }
        if (purpose.length() > MAX_PURPOSE) {
            throw new IllegalArgumentException("purpose must be at most %d characters.".formatted(MAX_PURPOSE));
        }
        CalendarNote note = notes.findByHousehold_UuidAndCalendarId(householdId, calendar.id())
                .orElseGet(() -> new CalendarNote(households.get(householdId), calendar.id()));
        if (note.isSaidByMember() && !saidByMember) {
            if (!note.hasPurpose()) {
                note.write(purpose, note.getUse(), true, Instant.now());
                return notes.save(note);
            }
            throw new IllegalArgumentException("A member said what %s is for: \"%s\". Their word wins.".formatted(calendar.name(), note.getPurpose()));
        }
        if (use == CalendarNote.Use.IGNORED) {
            activeCalendars.deleteAllByCalendarIdAndUser_FamilyGroup_Uuid(calendar.id(), householdId);
        }
        note.write(purpose, use, saidByMember, Instant.now());
        return notes.save(note);
    }

    static String nameOf(AppUser member) {
        return member.getPublicDetails() == null ? member.getEmail() : member.getPublicDetails().getName();
    }
}
