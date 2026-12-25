package com.harding.hestia.controller.area;

import com.fasterxml.jackson.databind.node.NullNode;
import com.harding.hestia.dto.area.AreaDtos.HouseInput;
import com.harding.hestia.dto.area.AreaDtos.HouseView;
import com.harding.hestia.entity.area.HousePicture;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.HouseLookService;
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

/** The House area: the household's home, its drawing, and the look that dresses the drawing up. */
@RestController
@RequestMapping("/house")
public class HouseController {

    private final HouseService houses;
    private final HousePictureService pictures;
    private final HouseLookService looks;

    public HouseController(HouseService houses, HousePictureService pictures, HouseLookService looks) {
        this.houses = houses;
        this.pictures = pictures;
        this.looks = looks;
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
        return keptPng(pictures.pictureOf(MemberHousehold.of(member)).map(HousePicture::getPng));
    }

    /** Asks Hestia to draw the house again. Returns the chat in which the agent replies. */
    @PostMapping("/picture/draw")
    @ResponseStatus(HttpStatus.ACCEPTED)
    DrawStarted draw(@AuthenticationPrincipal AppUser member) {
        return new DrawStarted(pictures.draw(member, MemberHousehold.of(member)).getId());
    }

    /** The URL carries the look's madeAt as v, as the picture's URL does. */
    @GetMapping(value = "/look/picture", produces = MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> look(@AuthenticationPrincipal AppUser member) {
        return keptPng(looks.pictureOf(MemberHousehold.of(member)));
    }

    /** Asks Hestia to dress the house up. Returns the chat in which the agent replies. */
    @PostMapping("/look/draw")
    @ResponseStatus(HttpStatus.ACCEPTED)
    DrawStarted drawLook(@AuthenticationPrincipal AppUser member, @RequestBody LookWish wish) {
        return new DrawStarted(looks.draw(member, MemberHousehold.of(member), wish.look()).getId());
    }

    @DeleteMapping("/look")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void takeOffLook(@AuthenticationPrincipal AppUser member) {
        looks.takeOff(MemberHousehold.of(member));
    }

    private static ResponseEntity<byte[]> keptPng(Optional<byte[]> png) {
        return png.map(bytes -> ResponseEntity.ok()
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable())
                        .body(bytes))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    record DrawStarted(UUID conversationId) {
    }

    /** What the member wants to see, like "Christmas" or "Bunting for Emma's birthday". */
    record LookWish(String look) {
    }
}
