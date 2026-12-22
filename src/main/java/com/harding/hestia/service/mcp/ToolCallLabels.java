package com.harding.hestia.service.mcp;

import com.harding.hestia.service.calendar.CalendarChangeService.Added;
import com.harding.hestia.service.calendar.CalendarChangeService.Changed;
import com.harding.hestia.service.calendar.CalendarChangeService.Outcome;
import com.harding.hestia.service.mail.HouseholdMailService.MailSearch;

/** What a member sees for one tool call in the trail of a reply. */
final class ToolCallLabels {

    private static final int QUERY_LENGTH = 40;

    private ToolCallLabels() {
    }

    static String describe(String tool, ToolArguments args, Object result) {
        return switch (tool) {
            case "search_mail" -> mailSearch(args.string("query"), (MailSearch) result);
            case "read_mail" -> "Read an email";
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
            case "save_bill" -> "Saved a bill";
            case "add_meter_reading" -> "Added a meter reading";
            case "list_missing_logos" -> "Checked which logos are missing";
            case "save_logo" -> "Added a logo";
            case "list_todos" -> "Looked at your todos";
            case "add_todo" -> "Added a todo";
            case "close_todo" -> "Closed a todo";
            case "change_todo" -> "Changed a todo";
            case "list_questions" -> "Checked what you told Hestia";
            case "ask_member" -> "Asked a question on Home";
            default -> "Used " + tool.replace('_', ' ');
        };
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
