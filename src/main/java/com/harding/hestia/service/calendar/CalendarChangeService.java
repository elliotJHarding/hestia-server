package com.harding.hestia.service.calendar;

import com.harding.hestia.entity.calendar.CalendarProposal;
import com.harding.hestia.entity.calendar.CalendarProposal.Kind;
import com.harding.hestia.entity.calendar.CalendarProposal.Status;
import com.harding.hestia.entity.calendar.HestiaEvent;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.CalendarConnectionRepository;
import com.harding.hestia.repository.CalendarProposalRepository;
import com.harding.hestia.repository.HestiaEventRepository;
import com.harding.hestia.service.area.Households;
import com.harding.hestia.service.calendar.CalendarGateway.CalendarEvent;
import com.harding.hestia.service.calendar.CalendarGateway.EventDetails;
import com.harding.hestia.service.calendar.HouseholdCalendars.Found;
import com.harding.hestia.service.calendar.HouseholdCalendars.HouseholdCalendarEntry;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.Optional;
import java.util.UUID;

/**
 * Changes to the household's calendars. Hestia adds events, and changes the events that it added, at once. A change
 * to a member's event, or to a Hestia event that a member edited, waits for a member's approval. An event with
 * guests never changes, because Google can email them. Not transactional: it calls Google.
 */
@Service
public class CalendarChangeService {

    private static final int MAX_TITLE = 200;
    private static final int MAX_NOTES = 2000;
    private static final int MAX_REASON = 300;

    private final HouseholdCalendars calendars;
    private final HouseholdCalendarService calendarService;
    private final CalendarGateway gateway;
    private final HestiaEventRepository hestiaEvents;
    private final CalendarProposalRepository proposals;
    private final CalendarConnectionRepository connections;
    private final Households households;

    public CalendarChangeService(HouseholdCalendars calendars, HouseholdCalendarService calendarService, CalendarGateway gateway,
                                 HestiaEventRepository hestiaEvents, CalendarProposalRepository proposals,
                                 CalendarConnectionRepository connections, Households households) {
        this.calendars = calendars;
        this.calendarService = calendarService;
        this.gateway = gateway;
        this.hestiaEvents = hestiaEvents;
        this.proposals = proposals;
        this.connections = connections;
        this.households = households;
    }

    /** clashes: other events at the same time, in any calendar that Hestia reads. */
    public record Added(String id, String calendar, boolean alreadyThere, List<String> clashes) {
    }

    public enum Outcome { DONE, WAITS_FOR_APPROVAL }

    public record Changed(Outcome outcome, String event) {
    }

    /** A null field means no change. start and end are as {@link EventTime#parse} reads them. */
    public record EventChanges(String title, String start, String end, String location, String notes, String toCalendarId) {
        boolean isEmpty() {
            return title == null && !hasTime() && location == null && notes == null && toCalendarId == null;
        }

        boolean hasTime() {
            return start != null || end != null;
        }

        EventDetails appliedTo(EventDetails current) {
            return changed(current, title, hasTime() ? EventTime.parse(start, end, current.time()) : null, location, notes);
        }
    }

    /** A null value means no change. */
    private static EventDetails changed(EventDetails current, String title, EventTime time, String location, String notes) {
        return new EventDetails(title == null ? current.title() : title, time == null ? current.time() : time,
                location == null ? current.location() : location, notes == null ? current.notes() : notes);
    }

    /** sourceEmailId: the email that the event comes from, so that the same email does not add it again. */
    public Added add(UUID householdId, String calendarId, EventDetails details, String sourceEmailId) {
        requireLengths(details.title(), details.notes());
        HouseholdCalendarEntry calendar = calendars.find(householdId).writable(calendarId);
        LocalDate firstDay = details.time().firstDay();
        requireNotAddedBefore(householdId, sourceEmailId, firstDay);

        List<HouseholdCalendar.Event> sameDays = calendarService.events(householdId, firstDay, details.time().lastDay()).events();
        Optional<HouseholdCalendar.Event> same = sameDays.stream()
                .filter(event -> event.title().equalsIgnoreCase(details.title()) && timeOf(event).equals(details.time())).findFirst();
        if (same.isPresent()) {
            return new Added(same.get().id(), same.get().calendar(), true, List.of());
        }

        AppUser writer = calendar.writers().getFirst();
        CalendarEvent added = call(writer, () -> gateway.add(writer, calendarId, details));
        hestiaEvents.save(new HestiaEvent(households.get(householdId), calendarId, added.id(), added.details().fingerprint(),
                sourceEmailId, firstDay));
        List<String> clashes = sameDays.stream().filter(event -> timeOf(event).clashesWith(details.time()))
                .map(event -> "%s (%s, %s)".formatted(event.title(), event.calendar(), event.start().toLocalTime())).toList();
        return new Added(EventRef.of(added).toString(), calendar.name(), false, clashes);
    }

    private void requireNotAddedBefore(UUID householdId, String sourceEmailId, LocalDate day) {
        if (sourceEmailId != null && hestiaEvents
                .findFirstByHousehold_UuidAndSourceEmailIdAndAddedForDay(householdId, sourceEmailId, day).isPresent()) {
            throw new IllegalArgumentException("This email already added an event for %s. If it is gone, a member removed it. Do not add it again."
                    .formatted(day));
        }
    }

    public Changed change(UUID householdId, String id, EventChanges changes, String reason) {
        if (changes.isEmpty()) {
            throw new IllegalArgumentException("Give at least one field to change.");
        }
        requireLengths(changes.title(), changes.notes());
        Target target = target(householdId, id);
        if (changes.toCalendarId() != null && target.event().repeats()) {
            throw new IllegalArgumentException("One day of a repeating event cannot move to another calendar.");
        }
        // Also when a member must approve: an approval must not fail because of the calendar.
        HouseholdCalendarEntry moveTo = changes.toCalendarId() == null ? null : target.found().writable(changes.toCalendarId());
        EventDetails wanted = changes.appliedTo(target.event().details());
        if (target.isUntouchedByMembers()) {
            apply(target, wanted, changes.toCalendarId());
            return new Changed(Outcome.DONE, wanted.title());
        }
        CalendarProposal proposal = proposalFor(target, Kind.CHANGE, reason)
                .changeWords(changes.title(), changes.location(), changes.notes());
        if (changes.hasTime()) {
            proposal.changeTime(wanted.time().allDay(), wanted.time().start(), wanted.time().end());
        }
        if (moveTo != null) {
            proposal.changeCalendar(moveTo.id(), moveTo.name());
        }
        return propose(proposal);
    }

    public Changed cancel(UUID householdId, String id, String reason) {
        Target target = target(householdId, id);
        if (target.isUntouchedByMembers()) {
            cancel(target);
            return new Changed(Outcome.DONE, target.event().details().title());
        }
        return propose(proposalFor(target, Kind.CANCEL, reason));
    }

    // --- approvals

    public List<CalendarProposal> waiting(UUID householdId) {
        return proposals.findAllByHousehold_UuidAndStatusAndCurrentEndGreaterThanEqualOrderByCurrentStart(
                householdId, Status.WAITING, LocalDate.now(EventTime.ZONE).atStartOfDay());
    }

    /** Makes the change, unless somebody changed the event after Hestia proposed it. */
    public void approve(AppUser member, UUID householdId, UUID proposalId) {
        CalendarProposal proposal = waitingProposal(householdId, proposalId);
        Target target;
        try {
            target = target(householdId, new EventRef(proposal.getCalendarId(), proposal.getEventId()).toString());
        } catch (NoSuchElementException e) {
            throw outOfDate(proposal, member);
        }
        if (!target.event().details().fingerprint().equals(proposal.getFingerprint())) {
            throw outOfDate(proposal, member);
        }
        if (proposal.getKind() == Kind.CANCEL) {
            cancel(target);
        } else {
            apply(target, wantedBy(proposal, target.event().details()), proposal.getNewCalendarId());
        }
        decide(proposal, Status.APPROVED, member);
    }

    public void decline(AppUser member, UUID householdId, UUID proposalId) {
        decide(waitingProposal(householdId, proposalId), Status.DECLINED, member);
    }

    private CalendarProposal waitingProposal(UUID householdId, UUID proposalId) {
        return proposals.findByIdAndHousehold_Uuid(proposalId, householdId)
                .filter(proposal -> proposal.getStatus() == Status.WAITING)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "This change no longer waits for approval."));
    }

    private ResponseStatusException outOfDate(CalendarProposal proposal, AppUser member) {
        decide(proposal, Status.OUT_OF_DATE, member);
        return new ResponseStatusException(HttpStatus.CONFLICT, "Somebody changed this event since. Hestia did not touch it.");
    }

    private void decide(CalendarProposal proposal, Status status, AppUser member) {
        proposal.decide(status, HouseholdCalendars.nameOf(member));
        proposals.save(proposal);
    }

    private static EventDetails wantedBy(CalendarProposal proposal, EventDetails current) {
        EventTime time = proposal.getNewStart() == null ? null
                : new EventTime(proposal.getNewAllDay(), proposal.getNewStart(), proposal.getNewEnd());
        return changed(current, proposal.getNewTitle(), time, proposal.getNewLocation(), proposal.getNewNotes());
    }

    private Changed propose(CalendarProposal proposal) {
        proposals.findAllByHousehold_UuidAndStatusAndCalendarIdAndEventId(proposal.getHousehold().getUuid(), Status.WAITING,
                proposal.getCalendarId(), proposal.getEventId()).forEach(older -> {
            older.decide(Status.OUT_OF_DATE, "Hestia");
            proposals.save(older);
        });
        proposals.save(proposal);
        return new Changed(Outcome.WAITS_FOR_APPROVAL, proposal.getCurrentTitle());
    }

    private CalendarProposal proposalFor(Target target, Kind kind, String reason) {
        if (reason != null && reason.length() > MAX_REASON) {
            throw new IllegalArgumentException("reason must be at most %d characters.".formatted(MAX_REASON));
        }
        EventDetails details = target.event().details();
        return new CalendarProposal(households.get(target.householdId()), kind, reason)
                .about(target.calendar().id(), target.calendar().name(), target.event().id(), details.fingerprint())
                .current(details.title(), details.time().allDay(), details.time().start(), details.time().end());
    }

    // --- the event

    /** hestiaEvent is null for an event that a member added. */
    private record Target(UUID householdId, Found found, HouseholdCalendarEntry calendar, CalendarEvent event, HestiaEvent hestiaEvent) {
        boolean isUntouchedByMembers() {
            return hestiaEvent != null && hestiaEvent.getFingerprint().equals(event.details().fingerprint());
        }
    }

    private Target target(UUID householdId, String id) {
        EventRef ref = EventRef.parse(id);
        Found found = calendars.find(householdId);
        HouseholdCalendarEntry calendar = found.writable(ref.calendarId());
        AppUser writer = calendar.writers().getFirst();
        CalendarEvent event = call(writer, () -> gateway.event(writer, ref.calendarId(), ref.eventId()));
        if (event.hasGuests()) {
            throw new IllegalArgumentException("%s has guests, and Google can email them about a change. A member must change it in Google Calendar."
                    .formatted(event.details().title()));
        }
        HestiaEvent hestiaEvent = hestiaEvents
                .findByHousehold_UuidAndCalendarIdAndEventId(householdId, ref.calendarId(), ref.eventId()).orElse(null);
        return new Target(householdId, found, calendar, event, hestiaEvent);
    }

    /** toCalendarId is null when the event stays in its calendar. */
    private void apply(Target target, EventDetails wanted, String toCalendarId) {
        boolean untouched = target.isUntouchedByMembers();
        AppUser writer = writerFor(target, toCalendarId);
        String eventId = target.event().id();
        CalendarEvent written = call(writer, () -> {
            String calendarId = target.calendar().id();
            if (toCalendarId != null && !toCalendarId.equals(calendarId)) {
                gateway.move(writer, calendarId, eventId, toCalendarId);
                calendarId = toCalendarId;
            }
            return gateway.change(writer, calendarId, eventId, wanted);
        });
        if (target.hestiaEvent() != null) {
            // An event that a member edited stays theirs: its fingerprint stays the old one.
            target.hestiaEvent().written(written.calendarId(),
                    untouched ? written.details().fingerprint() : target.hestiaEvent().getFingerprint());
            hestiaEvents.save(target.hestiaEvent());
        }
    }

    private void cancel(Target target) {
        AppUser writer = target.calendar().writers().getFirst();
        call(writer, () -> {
            gateway.cancel(writer, target.calendar().id(), target.event().id());
            return null;
        });
    }

    /** To move an event, one member must be able to edit both calendars. */
    private static AppUser writerFor(Target target, String toCalendarId) {
        List<AppUser> writers = target.calendar().writers();
        if (toCalendarId == null) {
            return writers.getFirst();
        }
        List<Long> writersThere = target.found().writable(toCalendarId).writers().stream().map(AppUser::getId).toList();
        return writers.stream().filter(writer -> writersThere.contains(writer.getId())).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("No member can edit both calendars, so the event cannot move."));
    }

    @FunctionalInterface
    private interface GoogleCall<T> {
        T run() throws IOException;
    }

    private <T> T call(AppUser writer, GoogleCall<T> request) {
        try {
            return request.run();
        } catch (CalendarRefusedException e) {
            if (e.isGrantTooNarrow()) {
                // The Household screen then offers to connect the calendar again.
                connections.deleteByMember(writer);
            }
            throw e;
        } catch (IOException e) {
            throw CalendarRefusedException.because("Google Calendar did not answer. Try again later.", e);
        }
    }

    private static EventTime timeOf(HouseholdCalendar.Event event) {
        return new EventTime(event.allDay(), local(event.start()), local(event.end()));
    }

    private static LocalDateTime local(OffsetDateTime time) {
        return time.atZoneSameInstant(EventTime.ZONE).toLocalDateTime();
    }

    private static void requireLengths(String title, String notes) {
        if (title != null && title.length() > MAX_TITLE) {
            throw new IllegalArgumentException("title must be at most %d characters.".formatted(MAX_TITLE));
        }
        if (notes != null && notes.length() > MAX_NOTES) {
            throw new IllegalArgumentException("notes must be at most %d characters.".formatted(MAX_NOTES));
        }
    }
}
