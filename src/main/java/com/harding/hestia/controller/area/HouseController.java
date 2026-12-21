package com.harding.hestia.controller.area;

import com.fasterxml.jackson.databind.node.NullNode;
import com.harding.hestia.dto.area.AreaDtos.HouseInput;
import com.harding.hestia.dto.area.AreaDtos.HouseView;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.HousePictureService;
import com.harding.hestia.service.area.HouseService;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.Optional;
import java.util.UUID;

/** The House area: the household's home and its drawing. */
@RestController
@RequestMapping("/house")
public class HouseController {

    private final HouseService houses;
    private final HousePictureService pictures;

    public HouseController(HouseService houses, HousePictureService pictures) {
        this.houses = houses;
        this.pictures = pictures;
    }

    /** The house, or JSON null until someone saves it. Why null, not 404: a household with no house is normal. */
    @GetMapping
    Object get(@AuthenticationPrincipal AppUser member) {
        return houses.get(MemberHousehold.of(member)).<Object>map(house -> house).orElse(NullNode.getInstance());
    }

    @PutMapping
    HouseView save(@AuthenticationPrincipal AppUser member, @RequestBody HouseInput house) {
        UUID household = MemberHousehold.of(member);
        Optional<HouseView> before = houses.get(household);
        HouseView saved = houses.save(household, house, Actor.member(member));
        pictures.drawIfChanged(member, household, before, saved);
        return saved;
    }

    /** The URL carries pictureMadeAt as v, so a new picture has a new URL, and the app can keep each one. */
    @GetMapping(value = "/picture", produces = MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> picture(@AuthenticationPrincipal AppUser member) {
        return pictures.pictureOf(MemberHousehold.of(member))
                .map(picture -> ResponseEntity.ok()
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable())
                        .body(picture.getPng()))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    /** Asks Hestia to draw the house again. Returns the chat in which the agent replies. */
    @PostMapping("/picture/draw")
    @ResponseStatus(HttpStatus.ACCEPTED)
    DrawStarted draw(@AuthenticationPrincipal AppUser member) {
        return new DrawStarted(pictures.draw(member, MemberHousehold.of(member)).getId());
    }

    record DrawStarted(UUID conversationId) {
    }
}
