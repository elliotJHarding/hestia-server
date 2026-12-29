package com.harding.hestia.controller.area;

import com.harding.hestia.dto.review.ReviewDtos.BriefView;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.BriefService;
import com.harding.hestia.service.push.QuietHours;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.time.LocalDate;

/** This morning's brief. A line for one member does not exist for the other members. */
@RestController
@RequestMapping("/brief")
public class BriefController {

    private final BriefService briefs;
    private final QuietHours quietHours;

    public BriefController(BriefService briefs, QuietHours quietHours) {
        this.briefs = briefs;
        this.quietHours = quietHours;
    }

    /** No lines when there is no brief today, or when the member closed it. */
    @GetMapping
    BriefView today(@AuthenticationPrincipal AppUser member) {
        MemberHousehold.of(member);
        return briefs.briefFor(member, day());
    }

    @PostMapping("/close")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void close(@AuthenticationPrincipal AppUser member) {
        MemberHousehold.of(member);
        briefs.close(member, day());
    }

    private LocalDate day() {
        return quietHours.dayAt(Instant.now());
    }
}
