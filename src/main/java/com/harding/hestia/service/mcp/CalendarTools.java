package com.harding.hestia.service.mcp;

import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.calendar.CalendarNote;
import com.harding.hestia.service.calendar.CalendarChangeService;
import com.harding.hestia.service.calendar.CalendarChangeService.EventChanges;
import com.harding.hestia.service.calendar.CalendarGateway.EventDetails;
import com.harding.hestia.service.calendar.EventTime;
import com.harding.hestia.service.calendar.HouseholdCalendar;
import com.harding.hestia.service.calendar.HouseholdCalendarService;
import com.harding.hestia.service.calendar.HouseholdCalendars;
import com.harding.hestia.service.calendar.HouseholdCalendars.HouseholdCalendarEntry;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.harding.hestia.service.mcp.McpSchemas.*;

/**
 * The household's Google calendars, for the main agent. It works out what each calendar is for, and adds, changes and
 * cancels events. {@link CalendarChangeService} decides which changes wait for a member's approval.
 */
@Component
public class CalendarTools implements McpToolSet {

    static final int MAX_DAYS = 31;

    private static final String TIME = "A day like 2026-12-16 for an all-day event, else a local time like 2026-12-16T15:30.";

    private final HouseholdCalendars calendars;
    private final HouseholdCalendarService events;
    private final CalendarChangeService changes;
    private final McpTools mcpTools;

    public CalendarTools(HouseholdCalendars calendars, HouseholdCalendarService events, CalendarChangeService changes,
                         McpTools mcpTools) {
        this.calendars = calendars;
        this.events = events;
        this.changes = changes;
        this.mcpTools = mcpTools;
    }

    /** purpose and use are null for a calendar that nobody worked out yet. */
    record CalendarView(String id, String name, String description, List<String> owners, boolean canEdit,
                        String purpose, CalendarNote.Use use, boolean saidByMember) {
        static CalendarView of(HouseholdCalendarEntry calendar) {
            return new CalendarView(calendar.id(), calendar.name(), calendar.description(), calendar.owners(), calendar.isEditable(),
                    calendar.note().filter(CalendarNote::hasPurpose).map(CalendarNote::getPurpose).orElse(null),
                    calendar.note().map(CalendarNote::getUse).orElse(null),
                    calendar.note().map(CalendarNote::isSaidByMember).orElse(false));
        }
    }

    record CalendarList(List<CalendarView> calendars, List<String> membersNotIncluded) {
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        if (tokenClass != AgentTokenClass.MAIN) {
            return List.of();
        }
        return List.of(listCalendars(), saveNote(), getEvents(), addEvent(), changeEvent(), cancelEvent());
    }

    private SyncToolSpecification listCalendars() {
        return mcpTools.read("list_calendars",
                "The Google calendars that the household's members can see: whose each is, whether Hestia can edit it, and "
                        + "your note about what it is for. A calendar with no purpose is new to you.",
                Map.of(),
                (household, args) -> {
                    var found = calendars.find(household);
                    return new CalendarList(found.calendars().stream().map(CalendarView::of).toList(), found.membersNotIncluded());
                });
    }

    private SyncToolSpecification saveNote() {
        return mcpTools.record("save_calendar_note",
                "Saves what a calendar is for, so that you put each event in the right one. What a member said always "
                        + "wins over what you infer.",
                Map.of("calendarId", string("The calendar's id from list_calendars."),
                        "purpose", string("Whose events and which kind go in it, in one or two sentences, at most 500 characters."),
                        "use", oneOf("EVENTS: you add events to it. READ_ONLY: you only read it, for example public holidays. "
                                + "IGNORED: Hestia no longer reads it.", CalendarNote.Use.values()),
                        "saidByMember", bool("True only when a member told you this in the chat. Default: false.")),
                List.of("calendarId", "purpose", "use"),
                (household, args) -> {
                    HouseholdCalendarEntry calendar = calendars.find(household).get(args.string("calendarId"));
                    CalendarNote note = calendars.saveNote(household, calendar, args.string("purpose"),
                            CalendarNote.Use.valueOf(args.string("use")), Boolean.parseBoolean(args.string("saidByMember")));
                    return Map.of("calendar", calendar.name(), "purpose", note.getPurpose(), "use", note.getUse());
                });
    }

    private SyncToolSpecification getEvents() {
        return mcpTools.read("get_calendar_events",
                "Events from the household's calendars, merged. The same event in two calendars shows once, with both "
                        + "members. An all-day event ends on its last day. At most %d days.".formatted(MAX_DAYS),
                Map.of("from", date("First day, ISO format. Default: today."),
                        "to", date("Last day, ISO format. Default: 6 days after from."),
                        "calendarId", string("Only this calendar, from list_calendars. Default: every calendar that Hestia reads.")),
                (household, args) -> eventsOf(household, args));
    }

    private HouseholdCalendar eventsOf(UUID household, ToolArguments args) {
        LocalDate from = args.date("from", LocalDate.now(EventTime.ZONE));
        LocalDate to = args.date("to", from.plusDays(6));
        HouseholdReadTools.requireRange(from, to, MAX_DAYS);
        String calendarId = args.string("calendarId");
        return calendarId == null ? events.events(household, from, to) : events.eventsOf(household, calendarId, from, to);
    }

    private SyncToolSpecification addEvent() {
        return mcpTools.record("add_calendar_event",
                "Adds an event to a calendar whose use is EVENTS. It cannot invite guests or repeat. If the same event is "
                        + "already in a calendar, you get that one back. Gives the events at the same time as clashes.",
                Map.of("calendarId", string("The calendar that fits the event, from list_calendars."),
                        "title", string("A short title, like 'Dentist: Alex' or 'Boiler service'."),
                        "start", string(TIME),
                        "end", string("As start. For an all-day event, the last day. Default: one hour after start, or the same day."),
                        "location", string("The place, if known."),
                        "notes", string("What to bring and other details, at most 2,000 characters. For an event from an email, name "
                                + "the sender and day of the email."),
                        "sourceEmailId", string("The id of the email that the event comes from, from search_mail.")),
                List.of("calendarId", "title", "start"),
                (household, args) -> changes.add(household, args.string("calendarId"),
                        new EventDetails(required(args, "title"), EventTime.parse(args.string("start"), args.string("end"), null),
                                args.string("location"), args.string("notes")),
                        args.string("sourceEmailId")));
    }

    private SyncToolSpecification changeEvent() {
        return mcpTools.record("change_calendar_event",
                "Changes an event, or moves it to another calendar. Give only the fields that change. An event that you added "
                        + "changes at once (DONE). A member's event changes only after a member approves it on Home "
                        + "(WAITS_FOR_APPROVAL). For a repeating event, only this day changes.",
                Map.of("id", string("The event's id from get_calendar_events."),
                        "title", string("The new title."),
                        "start", string("The new start. " + TIME),
                        "end", string("The new end. Default: the event keeps its length."),
                        "location", string("The new place."),
                        "notes", string("The new details. They replace the old ones."),
                        "toCalendarId", string("The calendar to move it to, from list_calendars."),
                        "reason", string("Why, in one short sentence. The member reads it when they approve.")),
                List.of("id", "reason"),
                (household, args) -> changes.change(household, args.string("id"),
                        new EventChanges(args.string("title"), args.string("start"), args.string("end"), args.string("location"),
                                args.string("notes"), args.string("toCalendarId")),
                        args.string("reason")));
    }

    private SyncToolSpecification cancelEvent() {
        return mcpTools.record("cancel_calendar_event",
                "Removes an event from its calendar. An event that you added goes at once (DONE). A member's event goes only "
                        + "after a member approves it on Home (WAITS_FOR_APPROVAL). For a repeating event, only this day goes.",
                Map.of("id", string("The event's id from get_calendar_events."),
                        "reason", string("Why, in one short sentence. The member reads it when they approve.")),
                List.of("id", "reason"),
                (household, args) -> changes.cancel(household, args.string("id"), args.string("reason")));
    }

    private static String required(ToolArguments args, String name) {
        String value = args.string(name);
        if (value == null) {
            throw new IllegalArgumentException(name + " is required.");
        }
        return value;
    }
}
