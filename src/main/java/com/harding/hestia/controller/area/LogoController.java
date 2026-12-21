package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.LogoView;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.LogoService;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

/** The logos of the organisations on the area rows. The agent saves them; the app matches them by name. */
@RestController
@RequestMapping("/logos")
public class LogoController {

    private final LogoService logos;

    public LogoController(LogoService logos) {
        this.logos = logos;
    }

    @GetMapping
    List<LogoView> list(@AuthenticationPrincipal AppUser member) {
        return logos.list(MemberHousehold.of(member));
    }

    /** The URL carries savedAt as v, so a new logo has a new URL, and the app can keep each one. */
    @GetMapping(value = "/{id}/image", produces = MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> image(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        return ResponseEntity.ok()
                .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable())
                .body(logos.png(MemberHousehold.of(member), id));
    }
}
