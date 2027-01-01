package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.TripInput;
import com.harding.hestia.dto.area.AreaDtos.TripView;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.TripService;
import com.harding.hestia.service.area.TripPictureService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** The Holidays area: the household's trips. */
@RestController
@RequestMapping("/trips")
public class TripController {

    private final TripService trips;
    private final TripPictureService pictures;

    public TripController(TripService trips, TripPictureService pictures) {
        this.trips = trips;
        this.pictures = pictures;
    }

    @GetMapping
    List<TripView> list(@AuthenticationPrincipal AppUser member) {
        return trips.list(MemberHousehold.of(member));
    }

    @PostMapping
    TripView add(@AuthenticationPrincipal AppUser member, @RequestBody TripInput trip) {
        UUID household = MemberHousehold.of(member);
        TripView added = trips.save(household, null, trip, Actor.member(member));
        pictures.drawIfChanged(member, household, null, added);
        return added;
    }

    @PutMapping("/{id}")
    TripView change(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody TripInput trip) {
        UUID household = MemberHousehold.of(member);
        TripView before = trips.get(household, id);
        TripView changed = trips.save(household, id, trip, Actor.member(member));
        pictures.drawIfChanged(member, household, before, changed);
        return changed;
    }

    /** The URL carries pictureMadeAt as v, so a new picture has a new URL, and the app can keep each one. */
    @GetMapping(value = "/{id}/picture", produces = MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> picture(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        return pictures.pictureOf(MemberHousehold.of(member), id)
                .map(picture -> ResponseEntity.ok()
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable())
                        .body(picture.getPng()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Asks Hestia to draw the place again. Returns the chat in which the agent replies. */
    @PostMapping("/{id}/picture/draw")
    @ResponseStatus(HttpStatus.ACCEPTED)
    DrawStarted draw(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        return new DrawStarted(pictures.draw(member, MemberHousehold.of(member), id).getId());
    }

    record DrawStarted(UUID conversationId) {
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        trips.delete(MemberHousehold.of(member), id);
    }
}
