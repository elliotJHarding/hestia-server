package com.harding.hestia.controller;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.agent.HouseholdAgents;
import com.harding.hestia.service.household.HouseholdInviteService;
import com.harding.hestia.service.household.HouseholdInviteService.InviteLink;
import com.harding.hestia.service.household.HouseholdInviteService.InvitePreview;
import com.harding.hestia.service.household.Operators;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

/** The member's place in a household: how they get in, and what still waits for them there. */
@RestController
public class HouseholdController {

    /**
     * joined: the member is in a household. agentReady: the household connected its own agent, so chats and Discovery work.
     * needsWelcome: the member accepted an invite and did not finish the welcome steps.
     * operator: the member runs this server, so they can open a household for somebody else.
     * runBy: the first name of the person who runs this server, or null. email: the member's own address.
     */
    public record HouseholdStatus(boolean joined, boolean agentReady, boolean needsWelcome, boolean operator,
                                  String runBy, String email) {
    }

    private final HouseholdInviteService invites;
    private final HouseholdAgents agents;
    private final Operators operators;

    public HouseholdController(HouseholdInviteService invites, HouseholdAgents agents, Operators operators) {
        this.invites = invites;
        this.agents = agents;
        this.operators = operators;
    }

    @GetMapping("/household")
    HouseholdStatus status(@AuthenticationPrincipal AppUser member) {
        return new HouseholdStatus(member.getFamilyGroup() != null, agents.serves(member), invites.needsWelcome(member),
                operators.include(member), operators.firstName().orElse(null), member.getEmail());
    }

    @PostMapping("/household/welcomed")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void welcomed(@AuthenticationPrincipal AppUser member) {
        invites.welcomed(member);
    }

    @PostMapping("/household/invites")
    @ResponseStatus(HttpStatus.CREATED)
    InviteLink invite(@AuthenticationPrincipal AppUser member) {
        return invites.invite(member);
    }

    /** For the operator: a new, empty household, and the invite for its first member. They connect their own agent. */
    @PostMapping("/households")
    @ResponseStatus(HttpStatus.CREATED)
    InviteLink open(@AuthenticationPrincipal AppUser operator) {
        return invites.openHousehold(operator);
    }

    /** Public: the invited person reads it before they sign in. */
    @GetMapping("/invites/{code}")
    InvitePreview preview(@PathVariable String code) {
        return invites.preview(code);
    }

    @PostMapping("/invites/{code}/accept")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void accept(@PathVariable String code, @AuthenticationPrincipal AppUser member) {
        invites.accept(code, member);
    }
}
