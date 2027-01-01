package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.*;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.CustomAreaService;
import com.harding.hestia.service.area.UpcomingDatesService;
import com.harding.hestia.service.calendar.HouseholdCalendar;
import com.harding.hestia.service.calendar.HouseholdCalendarService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The Calendar area's data, the dates coming up in every area, and the areas that the agent made.
 * Members cannot design an agent-made area; they can delete it, edit its notes and tick its checklists.
 */
@RestController
@RequestMapping("/areas")
public class AreaController {

    private final CustomAreaService areas;
    private final UpcomingDatesService upcomingDates;
    private final HouseholdCalendarService calendar;

    public AreaController(CustomAreaService areas, UpcomingDatesService upcomingDates, HouseholdCalendarService calendar) {
        this.areas = areas;
        this.upcomingDates = upcomingDates;
        this.calendar = calendar;
    }

    /** Today and the next six days. */
    @GetMapping("/calendar/week")
    HouseholdCalendar calendarWeek(@AuthenticationPrincipal AppUser member) {
        LocalDate today = LocalDate.now();
        return calendar.dayByDay(MemberHousehold.of(member), today, today.plusDays(6));
    }

    @GetMapping("/upcoming")
    List<UpcomingDate> upcoming(@AuthenticationPrincipal AppUser member, @RequestParam(defaultValue = "90") int days) {
        return upcomingDates.upcoming(MemberHousehold.of(member), days, LocalDate.now());
    }

    @GetMapping("/custom")
    List<CustomAreaSummary> customAreas(@AuthenticationPrincipal AppUser member) {
        return areas.summaries(MemberHousehold.of(member));
    }

    @GetMapping("/custom/{key}")
    CustomAreaView customArea(@AuthenticationPrincipal AppUser member, @PathVariable String key) {
        return areas.get(MemberHousehold.of(member), key);
    }

    /** A picture never changes: another one has another id. */
    @GetMapping(value = "/pictures/{id}", produces = MediaType.IMAGE_JPEG_VALUE)
    ResponseEntity<byte[]> picture(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable())
                .body(areas.pictureJpeg(MemberHousehold.of(member), id));
    }

    @DeleteMapping("/custom/{key}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AppUser member, @PathVariable String key) {
        areas.delete(MemberHousehold.of(member), key);
    }

    @PutMapping("/custom/{key}/blocks/{blockId}/notes")
    CustomAreaView setNotes(@AuthenticationPrincipal AppUser member, @PathVariable String key,
                            @PathVariable UUID blockId, @RequestBody NotesText notes) {
        return areas.setNotes(MemberHousehold.of(member), key, blockId, notes.text(), Actor.member(member));
    }

    @PutMapping("/custom/{key}/blocks/{blockId}/items/{itemId}/done")
    CustomAreaView setDone(@AuthenticationPrincipal AppUser member, @PathVariable String key,
                           @PathVariable UUID blockId, @PathVariable UUID itemId, @RequestBody Done done) {
        return areas.setDone(MemberHousehold.of(member), key, blockId, itemId, done.done(), Actor.member(member));
    }
}
