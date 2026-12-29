package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.WebJobDtos.*;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.WebJobService;
import com.harding.hestia.service.live.LiveTickets;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/** A member gives a todo to the household's runner, follows it, and takes over its page when it needs them. */
@RestController
public class WebJobController {

    private final WebJobService jobs;
    private final LiveTickets tickets;

    public WebJobController(WebJobService jobs, LiveTickets tickets) {
        this.jobs = jobs;
        this.tickets = tickets;
    }

    @GetMapping("/web-jobs")
    WebJobs list(@AuthenticationPrincipal AppUser member) {
        MemberHousehold.of(member);
        return jobs.list(member);
    }

    @PostMapping("/todos/{todoId}/web-job")
    WebJobView ask(@AuthenticationPrincipal AppUser member, @PathVariable UUID todoId, @RequestBody WebJobInput input) {
        MemberHousehold.of(member);
        return jobs.ask(member, todoId, input.brief());
    }

    @PostMapping("/web-jobs/{id}/stop")
    WebJobView stop(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        MemberHousehold.of(member);
        return jobs.stop(member, id);
    }

    /** A browser cannot send the member's token with a WebSocket, so the live connection opens with a ticket. */
    @PostMapping("/web-jobs/{id}/live-ticket")
    LiveTicket liveTicket(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        MemberHousehold.of(member);
        if (!jobs.isTurnOf(member, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hestia does not need you for this now.");
        }
        return new LiveTicket(tickets.issue(id));
    }
}
