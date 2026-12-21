package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.VehicleInput;
import com.harding.hestia.dto.area.AreaDtos.VehicleView;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.VehicleService;
import com.harding.hestia.service.area.VehiclePictureService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** The Cars area: the household's vehicles. */
@RestController
@RequestMapping("/vehicles")
public class VehicleController {

    private final VehicleService vehicles;
    private final VehiclePictureService pictures;

    public VehicleController(VehicleService vehicles, VehiclePictureService pictures) {
        this.vehicles = vehicles;
        this.pictures = pictures;
    }

    @GetMapping
    List<VehicleView> list(@AuthenticationPrincipal AppUser member) {
        return vehicles.list(MemberHousehold.of(member));
    }

    @PostMapping
    VehicleView add(@AuthenticationPrincipal AppUser member, @RequestBody VehicleInput vehicle) {
        UUID household = MemberHousehold.of(member);
        VehicleView added = vehicles.save(household, null, vehicle, Actor.member(member));
        pictures.drawIfChanged(member, household, null, added);
        return added;
    }

    @PutMapping("/{id}")
    VehicleView change(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody VehicleInput vehicle) {
        UUID household = MemberHousehold.of(member);
        VehicleView before = vehicles.get(household, id);
        VehicleView changed = vehicles.save(household, id, vehicle, Actor.member(member));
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

    /** Asks Hestia to draw the car again. Returns the chat in which the agent replies. */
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
        vehicles.delete(MemberHousehold.of(member), id);
    }
}
