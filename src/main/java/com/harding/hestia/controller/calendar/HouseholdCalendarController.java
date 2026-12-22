package com.harding.hestia.controller.calendar;

import com.harding.hestia.controller.ClientTypes;
import com.harding.hestia.controller.area.MemberHousehold;
import com.harding.hestia.entity.calendar.CalendarNote;
import com.harding.hestia.entity.calendar.CalendarProposal;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.calendar.CalendarChangeService;
import com.harding.hestia.service.calendar.ComingUp;
import com.harding.hestia.service.calendar.ComingUpService;
import com.harding.hestia.service.calendar.EventTime;
import com.harding.hestia.service.calendar.CalendarConnectionService;
import com.harding.hestia.service.calendar.CalendarRefusedException;
import com.harding.hestia.service.calendar.HouseholdCalendars;
import com.harding.hestia.service.calendar.HouseholdCalendars.HouseholdCalendarEntry;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** A member lets Hestia manage the calendar, sees what it thinks each calendar is for, and approves its changes. */
@RestController
@RequestMapping("/calendar")
public class HouseholdCalendarController {

    /** managed: this member lets Hestia manage events with their Google account. calendars: those it knows the purpose of. */
    public record CalendarManagementDto(boolean managed, List<CalendarNoteDto> calendars) {
    }

    public record CalendarNoteDto(String id, String name, String purpose, CalendarNote.Use use) {
        static Optional<CalendarNoteDto> of(HouseholdCalendarEntry calendar) {
            return calendar.note().map(note -> new CalendarNoteDto(calendar.id(), calendar.name(), note.getPurpose(), note.getUse()));
        }
    }

    public record ConnectCalendarRequest(String authCode, ClientTypes.GoogleCodeFlow codeFlow) {
    }

    public record EventTitle(String title) {
    }

    public record TimeDto(boolean allDay, LocalDateTime start, LocalDateTime end) {
    }

    /** A null new field means no change. */
    public record CalendarProposalDto(UUID id, CalendarProposal.Kind kind, String calendar, String title, TimeDto time,
                                      String newTitle, TimeDto newTime, String newLocation, String newNotes, String newCalendar,
                                      String reason) {
        static CalendarProposalDto of(CalendarProposal proposal) {
            return new CalendarProposalDto(proposal.getId(), proposal.getKind(), proposal.getCalendarName(), proposal.getCurrentTitle(),
                    new TimeDto(proposal.isCurrentAllDay(), proposal.getCurrentStart(), proposal.getCurrentEnd()),
                    proposal.getNewTitle(),
                    proposal.getNewStart() == null ? null : new TimeDto(proposal.getNewAllDay(), proposal.getNewStart(), proposal.getNewEnd()),
                    proposal.getNewLocation(), proposal.getNewNotes(), proposal.getNewCalendarName(), proposal.getReason());
        }
    }

    private final CalendarConnectionService connectionService;
    private final HouseholdCalendars calendars;
    private final CalendarChangeService changes;
    private final ComingUpService comingUp;

    public HouseholdCalendarController(CalendarConnectionService connectionService, HouseholdCalendars calendars,
                                       CalendarChangeService changes, ComingUpService comingUp) {
        this.connectionService = connectionService;
        this.calendars = calendars;
        this.changes = changes;
        this.comingUp = comingUp;
    }

    /** The events of the next two weeks, in the colours that the member sees in Google Calendar. */
    @GetMapping("/coming-up")
    public ComingUp comingUp(@AuthenticationPrincipal AppUser member) {
        return comingUp.comingUp(member, MemberHousehold.of(member), LocalDateTime.now(EventTime.ZONE));
    }

    /** Events with this title are no longer notable for the member. */
    @PostMapping("/hidden-titles")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void hide(@RequestBody EventTitle hidden, @AuthenticationPrincipal AppUser member) {
        comingUp.hide(member, hidden.title());
    }

    @DeleteMapping("/hidden-titles")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void show(@RequestParam String title, @AuthenticationPrincipal AppUser member) {
        comingUp.show(member, title);
    }

    @GetMapping("/management")
    public CalendarManagementDto management(@AuthenticationPrincipal AppUser member) {
        List<CalendarNoteDto> notes = member.getFamilyGroup() == null ? List.of()
                : calendars.find(member.getFamilyGroup().getUuid()).calendars().stream()
                .map(CalendarNoteDto::of).flatMap(Optional::stream).toList();
        return new CalendarManagementDto(calendars.isManagedBy(member), notes);
    }

    @PostMapping("/management")
    public CalendarManagementDto connect(@RequestBody ConnectCalendarRequest body, @AuthenticationPrincipal AppUser member,
                                         HttpServletRequest request) throws IOException {
        if (body.authCode() == null || body.authCode().isBlank()) {
            throw new IllegalArgumentException("authCode is required.");
        }
        connectionService.connect(member, body.authCode(), ClientTypes.googleRedirectUri(request, body.codeFlow()));
        return management(member);
    }

    /** The changes to members' own events that wait for approval. Any member of the household can decide. */
    @GetMapping("/proposals")
    public List<CalendarProposalDto> proposals(@AuthenticationPrincipal AppUser member) {
        return member.getFamilyGroup() == null ? List.of()
                : changes.waiting(member.getFamilyGroup().getUuid()).stream().map(CalendarProposalDto::of).toList();
    }

    @PostMapping("/proposals/{id}/approve")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void approve(@PathVariable UUID id, @AuthenticationPrincipal AppUser member) {
        changes.approve(member, MemberHousehold.of(member), id);
    }

    @PostMapping("/proposals/{id}/decline")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void decline(@PathVariable UUID id, @AuthenticationPrincipal AppUser member) {
        changes.decline(member, MemberHousehold.of(member), id);
    }

    @ExceptionHandler(CalendarRefusedException.class)
    ProblemDetail refused(CalendarRefusedException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }
}
