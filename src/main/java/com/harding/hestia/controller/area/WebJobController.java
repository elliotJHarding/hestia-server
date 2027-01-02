package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.WebJobDtos.*;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.WebJobPlanService;
import com.harding.hestia.service.area.WebJobQuestions;
import com.harding.hestia.service.area.WebJobService;
import com.harding.hestia.service.live.LiveTickets;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/** A member gives a todo to the household's runner or agrees to a job in a chat, follows it, and takes over its page when it needs them. */
@RestController
public class WebJobController {

    private final WebJobService jobs;
    private final WebJobPlanService plans;
    private final LiveTickets tickets;
    private final WebJobQuestions questions;

    public WebJobController(WebJobService jobs, WebJobPlanService plans, LiveTickets tickets, WebJobQuestions questions) {
        this.questions = questions;
        this.jobs = jobs;
        this.plans = plans;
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

    /** Hestia looks up what the job needs. The member then polls the plan. */
    @PostMapping("/todos/{todoId}/web-job-plan")
    WebJobPlanView startPlan(@AuthenticationPrincipal AppUser member, @PathVariable UUID todoId) {
        MemberHousehold.of(member);
        return plans.start(member, todoId);
    }

    @GetMapping("/todos/{todoId}/web-job-plan")
    WebJobPlanView plan(@AuthenticationPrincipal AppUser member, @PathVariable UUID todoId) {
        MemberHousehold.of(member);
        return plans.get(member, todoId);
    }

    /** The member agrees to the job that Hestia offered in their chat. */
    @PostMapping("/web-jobs/{id}/approve")
    WebJobView approve(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        MemberHousehold.of(member);
        return jobs.approve(member, id);
    }

    /** What the member answers to the questions of a page. */
    @PostMapping("/web-jobs/{id}/answers")
    WebJobView answer(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody JobAnswersInput input) {
        MemberHousehold.of(member);
        questions.answer(member, id, input);
        return jobs.get(member, id);
    }

    /** Starts a paused job again, with all that the member said. */
    @PostMapping("/web-jobs/{id}/carry-on")
    WebJobView carryOn(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        MemberHousehold.of(member);
        return jobs.carryOn(member, id);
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
        if (!jobs.canOpenPage(member, id)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hestia has no page to show now.");
        }
        return new LiveTicket(tickets.issue(id));
    }
}
