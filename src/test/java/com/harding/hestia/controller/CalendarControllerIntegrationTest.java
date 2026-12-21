package com.harding.hestia.controller;

import com.harding.hestia.base.BaseControllerTest;
import com.harding.meals.dto.Calendar;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.calendar.google.GoogleCalendarProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CalendarControllerIntegrationTest extends BaseControllerTest {

    private static final String ACTIVE = "/calendar/active";

    @MockitoBean
    private GoogleCalendarProvider googleCalendarProvider;

    private AppUser alex;

    @BeforeEach
    void setUp() throws Exception {
        super.baseSetUp();
        alex = createTestUser(uniqueEmail("alex"), "Alex");
        when(googleCalendarProvider.getCalendars(any())).thenReturn(List.of(calendar("family"), calendar("work")));
    }

    @Test
    void theCalendarsMarkedActiveAreSavedAndReturned() throws Exception {
        setActive(calendar("family").active(true), calendar("work").active(false))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].active").value(true))
                .andExpect(jsonPath("$[1].active").value(false));
    }

    @Test
    void aCalendarMarkedInactiveIsTurnedOff() throws Exception {
        setActive(calendar("family").active(true), calendar("work").active(true));

        setActive(calendar("family").active(false), calendar("work").active(true))
                .andExpect(jsonPath("$[0].active").value(false))
                .andExpect(jsonPath("$[1].active").value(true));
    }

    private ResultActions setActive(Calendar... calendars) throws Exception {
        return mockMvc.perform(authenticatedPost(ACTIVE, alex).content(objectMapper.writeValueAsString(List.of(calendars))));
    }

    private static Calendar calendar(String id) {
        return new Calendar().id(id).name(id).colour("#000000");
    }
}
