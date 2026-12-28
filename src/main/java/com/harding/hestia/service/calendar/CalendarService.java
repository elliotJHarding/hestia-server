package com.harding.hestia.service.calendar;

import com.harding.meals.dto.Calendar;
import com.harding.meals.dto.CalendarEventDto;
import com.harding.hestia.entity.user.ActiveCalendar;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.AccessTokenRepository;
import com.harding.hestia.repository.ActiveCalendarRepository;
import com.harding.hestia.service.auth.google.GoogleAuthService;
import com.harding.hestia.service.calendar.google.GoogleCalendarProvider;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.security.GeneralSecurityException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
public class CalendarService {

    private final GoogleCalendarProvider googleCalendarProvider;
    private final AccessTokenRepository accessTokenRepository;
    private final ActiveCalendarRepository activeCalendarRepository;
    private final GoogleAuthService googleAuthService;
    private final CalendarGateway gateway;

    public CalendarService(GoogleCalendarProvider googleCalendarProvider, AccessTokenRepository accessTokenRepository, ActiveCalendarRepository activeCalendarRepository, GoogleAuthService googleAuthService,
                           CalendarGateway gateway) {
        this.googleCalendarProvider = googleCalendarProvider;
        this.accessTokenRepository = accessTokenRepository;
        this.activeCalendarRepository = activeCalendarRepository;
        this.googleAuthService = googleAuthService;
        this.gateway = gateway;
    }

    public List<Calendar> findAllCalendars(AppUser user) throws IOException {
        List<String> activeCalendarIds = activeCalendarRepository.findByUser(user).stream()
                .map(ActiveCalendar::getCalendarId).toList();
        return googleCalendarProvider.getCalendars(user).stream().map(calendar ->
                new Calendar()
                        .id(calendar.getId())
                        .name(calendar.getName())
                        .colour(calendar.getColour())
                        .textColour(calendar.getTextColour())
                        .active(activeCalendarIds.contains(calendar.getId()))
        ).toList();
    }

    public List<CalendarEventDto> findAllEvents(AppUser user, LocalDate from, LocalDate to) throws GeneralSecurityException, IOException {
        List<ActiveCalendar> activeCalendars = activeCalendarRepository.findByUser(user);

        List<Calendar> calendars = googleCalendarProvider.getCalendars(user);

        List<String> calendarIds = calendars.stream()
                .map(Calendar::getId)
                .toList();

        activeCalendarRepository.deleteAll(
                activeCalendars.stream()
                        .filter(activeCalendar -> !calendarIds.contains(activeCalendar.getCalendarId()))
                        .toList()
        );

        Map<String, String> colourMap = calendars.stream()
                .collect(Collectors.toMap(Calendar::getId, Calendar::getColour));

        return activeCalendars.stream()
                .flatMap(activeCalendar ->
                        googleCalendarProvider.getEvents(
                                user, activeCalendar.getCalendarId(),
                                from, to
                        ).stream()
                                .map(calendarEvent -> calendarEvent.colour(colourMap.get(activeCalendar.getCalendarId())))
                ).toList();
    }

    public String getAuthorizationUrl(AppUser user) throws IOException {
        return googleAuthService.getAuthorizationUrl(user);
    }

    public void linkCalendar(String authCode, AppUser user) throws IOException {
        googleAuthService.authorize(authCode, user);
    }

    /** A member can connect their inbox only: Google then refuses the calendar. */
    public boolean isAuthorized(AppUser user) {
        if (!accessTokenRepository.existsById(user.getEmail())) {
            return false;
        }
        try {
            gateway.calendarsOf(user);
            return true;
        } catch (CalendarRefusedException e) {
            return !e.isGrantTooNarrow();
        } catch (IOException e) {
            // Google did not answer. The grant is there, and a fault at Google does not end it.
            return true;
        }
    }

    public void updateActiveCalendars(AppUser user, List<String> calendarIds) {
        List<ActiveCalendar> activeCalendars = activeCalendarRepository.findByUser(user);
        List<String> activeCalendarIds = activeCalendars.stream()
                        .map(ActiveCalendar::getCalendarId).toList();

        activeCalendarRepository.deleteAll(
                activeCalendars.stream()
                        .filter(activeCalendar ->
                                !calendarIds.contains(activeCalendar.getCalendarId())
                        )
                        .toList()
        );

        activeCalendarRepository.saveAll(
                calendarIds.stream()
                        .filter(calendarId ->
                                !activeCalendarIds.contains(calendarId)
                        )
                        .map(calendarId ->
                            new ActiveCalendar()
                                    .user(user)
                                    .calendarId(calendarId)
                        )
                        .toList()
        );
    }

}
