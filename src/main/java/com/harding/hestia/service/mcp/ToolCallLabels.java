package com.harding.hestia.service.mcp;

import com.harding.hestia.dto.area.WebJobDtos.ChatJobStart;
import com.harding.hestia.dto.preference.PreferenceDtos.PreferenceView;
import com.harding.hestia.entity.preference.Preference;
import com.harding.hestia.service.calendar.CalendarChangeService.Added;
import com.harding.hestia.service.calendar.CalendarChangeService.Changed;
import com.harding.hestia.service.calendar.CalendarChangeService.Outcome;
import com.harding.hestia.service.mail.HouseholdMailService.MailSearch;

/** What a member sees for one tool call: while it runs, and then in the trail of the reply. */
final class ToolCallLabels {

    private static final int QUERY_LENGTH = 40;

    private ToolCallLabels() {
    }

    /** While the call runs. Its result is not known, so a change that can need approval is only "Checking". */
    static String running(String tool, ToolArguments args) {
        return switch (tool) {
            case "guide" -> "Reading its instructions";
            case "search_mail" -> args.string("query") == null
                    ? "Searching the inboxes"
                    : "Searching the inboxes for “%s”".formatted(shorten(args.string("query")));
            case "read_mail" -> "Reading an email";
            case "read_attachment" -> "Reading an attachment";
            case "view_chat_picture" -> "Looking at your picture";
            case "get_calendar_events", "list_calendars" -> "Checking the calendar";
            case "add_calendar_event" -> "Adding an event to the calendar";
            case "change_calendar_event", "cancel_calendar_event" -> "Checking an event";
            case "get_upcoming_dates" -> "Checking the dates coming up";
            case "get_week" -> "Looking at the week's plan";
            case "get_purchase_history" -> "Looking at past shopping";
            case "list_meals" -> "Looking at your meals";
            case "list_areas" -> "Looking at your areas";
            case "list_vehicles" -> "Looking at your vehicles";
            case "list_insurance_policies" -> "Looking at your insurance policies";
            case "get_house", "list_house_items" -> "Looking at your house";
            case "list_bills", "list_meter_readings" -> "Looking at your bills";
            case "list_trips" -> "Looking at your trips";
            case "list_todos" -> "Looking at your todos";
            case "list_questions" -> "Checking what you told Hestia";
            case "list_follow_ups" -> "Looking at what is still open";
            case "list_missing_logos" -> "Checking which logos are missing";
            case "list_preferences" -> "Checking what you like";
            case "list_facts" -> "Checking what it knows";
            case "save_preference", "save_fact" -> "Remembering this";
            case "ask_member" -> "Asking a question on Home";
            case "start_web_job" -> "Opening the browser";
            case "tell_web_job" -> "Telling the browser";
            case "list_web_job_questions" -> "Checking what the site asks";
            default -> "Saving what it found";
        };
    }

    static String describe(String tool, ToolArguments args, Object result) {
        return switch (tool) {
            case "search_mail" -> mailSearch(args.string("query"), (MailSearch) result);
            case "guide" -> "Read its instructions";
            case "read_mail" -> "Read an email";
            case "read_attachment" -> "Read an attachment";
            case "view_chat_picture" -> "Looked at your picture";
            case "get_calendar_events" -> "Checked the calendar";
            case "list_calendars" -> "Looked at your calendars";
            case "save_calendar_note" -> "Noted what a calendar is for";
            case "add_calendar_event" -> ((Added) result).alreadyThere() ? "Found the event in the calendar" : "Added an event to " + ((Added) result).calendar();
            case "change_calendar_event" -> isDone(result) ? "Changed an event" : "Asked you to approve a change to an event";
            case "cancel_calendar_event" -> isDone(result) ? "Cancelled an event" : "Asked you to approve a cancelled event";
            case "get_upcoming_dates" -> "Checked the dates coming up";
            case "get_week" -> "Looked at the week's plan";
            case "get_purchase_history" -> "Looked at past shopping";
            case "list_meals" -> "Looked at your meals";
            case "list_areas" -> "Looked at your areas";
            case "list_vehicles" -> "Looked at your vehicles";
            case "list_insurance_policies" -> "Looked at your insurance policies";
            case "create_area" -> "Made a new area";
            case "update_area", "set_area_blocks" -> "Changed an area";
            case "save_vehicle" -> "Saved a vehicle";
            case "save_insurance_policy" -> "Saved an insurance policy";
            case "get_house", "list_house_items" -> "Looked at your house";
            case "save_house" -> "Saved your house";
            case "save_house_item" -> "Saved a house item";
            case "list_bills", "list_meter_readings" -> "Looked at your bills";
            case "list_trips" -> "Looked at your trips";
            case "save_trip" -> "Saved a trip";
            case "save_area_picture" -> "Added your picture to an area";
            case "save_bill" -> "Saved a bill";
            case "add_meter_reading" -> "Added a meter reading";
            case "list_missing_logos" -> "Checked which logos are missing";
            case "save_logo" -> "Added a logo";
            case "list_todos" -> "Looked at your todos";
            case "add_todo" -> "Added a todo";
            case "close_todo" -> "Closed a todo";
            case "change_todo" -> "Changed a todo";
            case "list_questions" -> "Checked what you told Hestia";
            case "list_follow_ups" -> "Looked at what is still open";
            case "save_follow_up" -> "Kept something to check later";
            case "close_follow_up" -> "Settled something that was open";
            case "prepare_todo" -> "Prepared a todo";
            case "list_preferences" -> "Checked what you like";
            case "save_preference" -> remembered((PreferenceView) result);
            case "list_facts" -> "Checked what it knows";
            case "save_fact" -> "Remembered an answer";
            case "ask_member" -> "Asked a question on Home";
            case "tell_web_job" -> "Passed your message to the browser";
            case "list_web_job_questions" -> "Checked what the site asks";
            case "start_web_job" -> ((ChatJobStart) result).outcome() == ChatJobStart.Outcome.NEEDS_APPROVAL
                    ? "Prepared a job for the browser" : "Started the browser";
            default -> "Used " + tool.replace('_', ' ');
        };
    }

    /** The words show only when they are kept: then one chat waits, so no other member reads them. */
    private static String remembered(PreferenceView preference) {
        return preference.status() == Preference.Status.KEPT
                ? "Remembered “%s”".formatted(preference.text())
                : "Asked on Home if it should remember something";
    }

    private static boolean isDone(Object result) {
        return ((Changed) result).outcome() == Outcome.DONE;
    }

    private static String mailSearch(String query, MailSearch search) {
        int inboxes = search.inboxesSearched().size();
        if (inboxes == 0) {
            return "Could not search the inboxes";
        }
        String where = inboxes == 1 ? search.inboxesSearched().getFirst() + "'s inbox" : inboxes + " inboxes";
        int found = search.messages().size();
        return "Searched %s for “%s” · %d %s".formatted(where, shorten(query), found, found == 1 ? "email" : "emails");
    }

    private static String shorten(String query) {
        String plain = query.replaceAll("[{}()\"]", "").replaceAll("\\s+", " ").strip();
        return plain.length() <= QUERY_LENGTH ? plain : plain.substring(0, QUERY_LENGTH - 1).strip() + "…";
    }
}
