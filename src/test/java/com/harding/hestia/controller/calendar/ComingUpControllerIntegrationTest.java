package com.harding.hestia.controller.calendar;

import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.token.GoogleOauthToken;
import com.harding.hestia.repository.AccessTokenRepository;
import com.harding.hestia.service.calendar.CalendarGateway;
import com.harding.hestia.service.calendar.CalendarGateway.CalendarEvent;
import com.harding.hestia.service.calendar.CalendarGateway.CalendarInfo;
import com.harding.hestia.service.calendar.CalendarGateway.EventDetails;
import com.harding.hestia.service.calendar.CalendarGateway.Look;
import com.harding.hestia.service.calendar.EventTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What is coming up for Alex, who sees four calendars in Google. */
class ComingUpControllerIntegrationTest extends BaseControllerTest {

    private static final LocalDate TOMORROW = LocalDate.now(EventTime.ZONE).plusDays(1);
    private static final String OWN = "alex-calendar";
    private static final String SAMS = "sam-calendar";
    private static final String FAMILY = "family123";
    private static final String HOLIDAYS = "en.uk#holiday@group.v.calendar.google.com";
    private static final String BLUE = "#039be5";
    private static final String PINK = "#d81b60";
    private static final String GREEN = "#33b679";

    @MockitoBean
    private CalendarGateway gateway;
    @Autowired
    private AccessTokenRepository grants;

    private AppUser alex;

    @BeforeEach
    void setUp() throws Exception {
        super.baseSetUp();
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", createTestFamilyGroup("Harding"));
        GoogleOauthToken grant = new GoogleOauthToken();
        grant.setId(alex.getEmail());
        grants.save(grant);
        alexSees(new Look(BLUE, true));
    }

    @Test
    void routineEventsAreNotNotable() throws Exception {
        has(OWN, once("Eye test", 9, 10), repeating("Work", 9, 17), birthday("Robin's birthday"));
        has(HOLIDAYS, once("Boxing Day", 0, 1));

        comingUp()
                .andExpect(jsonPath("$.events.length()").value(4))
                .andExpect(jsonPath("$.events[?(@.notable == true)].title").value(containsInAnyOrder("Eye test", "Robin's birthday")));
    }

    @Test
    void aLongEventThatIsAlreadyGoingOnDoesNotShow() throws Exception {
        has(OWN, event("Maternity leave", EventTime.days(TOMORROW.minusDays(200), TOMORROW.plusDays(150)), false, false, null),
                event("Trip", EventTime.days(TOMORROW.minusDays(2), TOMORROW.plusDays(1)), false, false, null));

        comingUp().andExpect(jsonPath("$.events[*].title").value(contains("Trip")));
    }

    @Test
    void aCalendarThatTheMemberTurnedOffInGoogleDoesNotShow() throws Exception {
        alexSees(new Look(BLUE, false));
        has(OWN, once("Eye test", 9, 10));

        comingUp().andExpect(jsonPath("$.events.length()").value(0));
    }

    @Test
    void anEventHasItsOwnColourElseItsCalendars() throws Exception {
        has(OWN, once("Eye test", 9, 10));
        has(FAMILY, event("Church lunch", EventTime.hours(TOMORROW.atTime(12, 0), TOMORROW.atTime(13, 0)), false, false, GREEN));

        comingUp()
                .andExpect(jsonPath("$.events[0].calendars[0].colour").value(BLUE))
                .andExpect(jsonPath("$.events[1].calendars[0].colour").value(GREEN));
    }

    @Test
    void theSameEventInTwoCalendarsShowsOnceWithBoth() throws Exception {
        has(OWN, once("Dinner", 19, 21));
        has(FAMILY, once("Dinner", 19, 21));

        comingUp()
                .andExpect(jsonPath("$.events.length()").value(1))
                .andExpect(jsonPath("$.events[0].calendars[*].colour").value(contains(BLUE, PINK)))
                .andExpect(jsonPath("$.events[0].clashesWith").isEmpty());
    }

    @Test
    void anEventClashesWithTheFamilysButNotWithAnotherMembers() throws Exception {
        has(OWN, once("Eye test", 9, 10), once("Dentist", 14, 15));
        has(SAMS, once("Haircut", 9, 10));
        has(FAMILY, repeating("School meeting", 14, 16));

        comingUp()
                .andExpect(jsonPath("$.events[?(@.title == 'Eye test')].clashesWith").value(contains((Object) null)))
                .andExpect(jsonPath("$.events[?(@.title == 'Dentist')].clashesWith").value(contains("School meeting")));
    }

    @Test
    void aMemberCanHideATitleAndShowItAgain() throws Exception {
        has(OWN, once("Recycling", 9, 10));

        mockMvc.perform(authenticatedPost("/calendar/hidden-titles", alex).content(toJson(Map.of("title", "Recycling"))))
                .andExpect(status().isNoContent());
        comingUp()
                .andExpect(jsonPath("$.events[0].notable").value(false))
                .andExpect(jsonPath("$.events[0].hidden").value(true));

        mockMvc.perform(authenticatedDelete("/calendar/hidden-titles?title=Recycling", alex)).andExpect(status().isNoContent());
        comingUp().andExpect(jsonPath("$.events[0].notable").value(true));
    }

    private ResultActions comingUp() throws Exception {
        return mockMvc.perform(authenticatedGet("/calendar/coming-up", alex)).andExpect(status().isOk());
    }

    private void alexSees(Look own) throws Exception {
        given(gateway.calendarsOf(any())).willReturn(List.of(
                new CalendarInfo(OWN, "Alex", null, true, true, own),
                new CalendarInfo(SAMS, "Sam", null, false, false, new Look("#8e24aa", true)),
                new CalendarInfo(FAMILY, "Family", null, true, false, new Look(PINK, true)),
                new CalendarInfo(HOLIDAYS, "Holidays", null, false, false, new Look("#7986cb", true))));
    }

    private void has(String calendarId, CalendarEvent... events) throws Exception {
        given(gateway.events(any(), eq(calendarId), any(), any())).willReturn(List.of(events));
    }

    private static CalendarEvent once(String title, int from, int to) {
        return event(title, hours(from, to), false, false, null);
    }

    private static CalendarEvent repeating(String title, int from, int to) {
        return event(title, hours(from, to), true, false, null);
    }

    private static CalendarEvent birthday(String title) {
        return event(title, EventTime.days(TOMORROW, TOMORROW), true, true, null);
    }

    private static EventTime hours(int from, int to) {
        return EventTime.hours(TOMORROW.atTime(from, 0), TOMORROW.atTime(to, 0));
    }

    private static CalendarEvent event(String title, EventTime time, boolean repeats, boolean birthday, String colour) {
        return new CalendarEvent("calendar", title, new EventDetails(title, time, null, null), false, repeats, birthday, colour, null);
    }
}
