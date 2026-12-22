package com.harding.hestia.service.calendar.google;

import java.util.Locale;
import java.util.Map;

/**
 * The colours that Google Calendar shows. The API gives a calendar the pale shades of the old Google Calendar, so each
 * one maps to the shade that the member sees now. Google does not document this. Checked against a member's calendars
 * on 2026-12-22.
 */
final class GoogleColours {

    private static final Map<String, String> CALENDAR_SHADES = Map.ofEntries(
            Map.entry("#ac725e", "#795548"),
            Map.entry("#d06b64", "#e67c73"),
            Map.entry("#f83a22", "#d50000"),
            Map.entry("#fa573c", "#f4511e"),
            Map.entry("#ff7537", "#ef6c00"),
            Map.entry("#ffad46", "#f09300"),
            Map.entry("#42d692", "#009688"),
            Map.entry("#16a765", "#0b8043"),
            Map.entry("#7bd148", "#7cb342"),
            Map.entry("#b3dc6c", "#c0ca33"),
            Map.entry("#fbe983", "#e4c441"),
            Map.entry("#fad165", "#f6bf26"),
            Map.entry("#92e1c0", "#33b679"),
            Map.entry("#9fe1e7", "#039be5"),
            Map.entry("#9fc6e7", "#4285f4"),
            Map.entry("#4986e7", "#3f51b5"),
            Map.entry("#9a9cff", "#7986cb"),
            Map.entry("#b99aff", "#b39ddb"),
            Map.entry("#c2c2c2", "#616161"),
            Map.entry("#cabdbf", "#a79b8e"),
            Map.entry("#cca6ac", "#ad1457"),
            Map.entry("#f691b2", "#d81b60"),
            Map.entry("#cd74e6", "#8e24aa"),
            Map.entry("#a47ae2", "#9e69af"));

    private static final Map<String, String> EVENT_SHADES = Map.ofEntries(
            Map.entry("1", "#7986cb"),
            Map.entry("2", "#33b679"),
            Map.entry("3", "#8e24aa"),
            Map.entry("4", "#e67c73"),
            Map.entry("5", "#f6bf26"),
            Map.entry("6", "#f4511e"),
            Map.entry("7", "#039be5"),
            Map.entry("8", "#616161"),
            Map.entry("9", "#3f51b5"),
            Map.entry("10", "#0b8043"),
            Map.entry("11", "#d50000"));

    /** Google shows birthdays as a calendar of their own, and the API does not give that calendar's colour. This is its default. */
    static final String BIRTHDAY = "#33b679";

    private GoogleColours() {
    }

    /** A colour that the member mixed themselves is not in the old set, and stays as it is. */
    static String ofCalendar(String apiColour) {
        return apiColour == null ? null : CALENDAR_SHADES.getOrDefault(apiColour.toLowerCase(Locale.ROOT), apiColour);
    }

    /** Null when the event has its calendar's colour. */
    static String ofEvent(String colorId) {
        return colorId == null ? null : EVENT_SHADES.get(colorId);
    }
}
