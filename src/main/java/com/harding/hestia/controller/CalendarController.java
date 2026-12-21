package com.harding.hestia.controller;

import com.harding.meals.dto.CalendarEventDto;
import com.harding.hestia.entity.user.AppUser;

import com.harding.meals.dto.Calendar;
import com.harding.hestia.service.calendar.CalendarService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.util.List;

@RestController
public class CalendarController {

    private final CalendarService calendarService;

    public CalendarController(CalendarService calendarService) {
        this.calendarService = calendarService;
    }

    @GetMapping("calendar/authorize")
    public String authorizeCalendar(@AuthenticationPrincipal AppUser principal) throws IOException {
        return calendarService.getAuthorizationUrl(principal);
    }

    @PostMapping("calendar/link")
    public void linkCalendar(@RequestBody String token, @AuthenticationPrincipal AppUser user) throws IOException {
        calendarService.linkCalendar(token, user);
    }

    @GetMapping("calendar/events/{start}/{end}")
    public List<CalendarEventDto> getEvents(@PathVariable LocalDate start, @PathVariable LocalDate end, @AuthenticationPrincipal AppUser user) throws GeneralSecurityException, IOException {
        return calendarService.findAllEvents(user, start, end).stream()
                .toList();
    }

    @GetMapping("calendar")
    public List<Calendar> getCalendars(@AuthenticationPrincipal AppUser principal) throws IOException {
        return calendarService.findAllCalendars(principal);
    }

    @GetMapping("calendar/authorized")
    public boolean isAuthorized(@AuthenticationPrincipal AppUser principal) {
        return calendarService.isAuthorized(principal);
    }

    /** Takes every calendar with its intended active flag, as in meals-contracts.yaml, and returns the list as saved. */
    @PostMapping("calendar/active")
    public List<Calendar> updateActiveCalendars(@RequestBody List<Calendar> calendars, @AuthenticationPrincipal AppUser principal) throws IOException {
        List<String> activeCalendarIds = calendars.stream()
                .filter(calendar -> Boolean.TRUE.equals(calendar.getActive()))
                .map(Calendar::getId)
                .toList();
        calendarService.updateActiveCalendars(principal, activeCalendarIds);
        return calendarService.findAllCalendars(principal);
    }

}
