package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.AnswerInput;
import com.harding.hestia.dto.review.ReviewDtos.FollowUpView;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.FollowUpService;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/**
 * What Hestia keeps in mind for the household. A member can say what Hestia needs to know, or end one. One that is for
 * another member does not exist here.
 */
@RestController
@RequestMapping("/follow-ups")
public class FollowUpController {

    private final FollowUpService followUps;

    public FollowUpController(FollowUpService followUps) {
        this.followUps = followUps;
    }

    @GetMapping
    List<FollowUpView> list(@AuthenticationPrincipal AppUser member) {
        MemberHousehold.of(member);
        return followUps.listFor(member);
    }

    @PostMapping("/{id}/answer")
    FollowUpView answer(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody AnswerInput input) {
        MemberHousehold.of(member);
        return followUps.answer(member, id, input.answer());
    }

    @PostMapping("/{id}/end")
    FollowUpView end(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        MemberHousehold.of(member);
        return followUps.end(member, id);
    }
}
