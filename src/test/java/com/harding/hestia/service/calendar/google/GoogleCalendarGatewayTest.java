package com.harding.hestia.service.calendar.google;

import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.calendar.model.Event;
import com.harding.hestia.service.calendar.CalendarGateway.CalendarEvent;
import com.harding.hestia.service.calendar.CalendarGateway.EventDetails;
import com.harding.hestia.service.calendar.EventTime;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/** Hestia's events to and from Google's JSON. */
class GoogleCalendarGatewayTest {

    private static final LocalDate JULY = LocalDate.of(2026, 7, 14);

    @Test
    void anAllDayEventEndsOnTheDayAfterItsLastDayAtGoogle() throws Exception {
        EventDetails trip = new EventDetails("Trip", EventTime.days(JULY, JULY.plusDays(2)), null, null);

        String json = json(trip);

        assertThat(json).contains("\"start\":{\"date\":\"2026-07-14\",\"dateTime\":null}", "\"end\":{\"date\":\"2026-07-17\",\"dateTime\":null}");
        assertThat(read(json).details()).isEqualTo(trip);
    }

    @Test
    void aTimeIsLocalInSummerToo() throws Exception {
        EventDetails dentist = new EventDetails("Dentist", EventTime.hours(JULY.atTime(15, 0), JULY.atTime(15, 30)), "High Street", "Bring the form");

        String json = json(dentist);

        assertThat(json).contains("\"dateTime\":\"2026-07-14T14:00:00.000Z\"", "\"date\":null", "\"timeZone\":\"Europe/London\"");
        assertThat(read(json).details()).isEqualTo(dentist);
    }

    @Test
    void anEventWithAttendeesHasGuests() throws Exception {
        CalendarEvent event = read("""
                {"id":"e","summary":"Dinner","start":{"date":"2026-07-14"},"end":{"date":"2026-07-15"},"attendees":[{"email":"a@b.c"}]}""");

        assertThat(event.hasGuests()).isTrue();
    }

    private static String json(EventDetails details) throws IOException {
        return GsonFactory.getDefaultInstance().toString(GoogleCalendarGateway.toGoogle(details));
    }

    private static CalendarEvent read(String json) throws IOException {
        return GoogleCalendarGateway.toEvent("family", GsonFactory.getDefaultInstance().fromString(json, Event.class));
    }
}
