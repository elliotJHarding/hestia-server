package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.WebJobDtos.*;
import com.harding.hestia.service.area.WebJobQuestions;
import com.harding.hestia.service.area.WebJobService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** The runner's side of the web jobs, with a RUNNER token. That token reaches nothing else. */
@RestController
@RequestMapping("/runner/jobs")
public class RunnerController {

    private final WebJobService jobs;
    private final WebJobQuestions questions;

    public RunnerController(WebJobService jobs, WebJobQuestions questions) {
        this.jobs = jobs;
        this.questions = questions;
    }

    /** 204 when no job waits. */
    @PostMapping("/next")
    ResponseEntity<RunnerJob> takeNext(@AuthenticationPrincipal UUID householdId) {
        return jobs.takeNext(householdId).map(ResponseEntity::ok).orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/{id}")
    RunnerJobStatus status(@AuthenticationPrincipal UUID householdId, @PathVariable UUID id) {
        return jobs.statusOf(householdId, id);
    }

    @PutMapping("/{id}/turn")
    RunnerJobStatus needMember(@AuthenticationPrincipal UUID householdId, @PathVariable UUID id, @RequestBody RunnerTurn turn) {
        return jobs.needMember(householdId, id, turn.turn());
    }

    @DeleteMapping("/{id}/turn")
    RunnerJobStatus goOn(@AuthenticationPrincipal UUID householdId, @PathVariable UUID id) {
        return jobs.goOn(householdId, id);
    }

    /** The member can look at the page while the runner works. */
    @PutMapping("/{id}/watch")
    RunnerJobStatus letMemberWatch(@AuthenticationPrincipal UUID householdId, @PathVariable UUID id, @RequestBody RunnerTurn watch) {
        return jobs.letMemberWatch(householdId, id, watch.turn());
    }

    @PostMapping("/{id}/steps")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void addStep(@AuthenticationPrincipal UUID householdId, @PathVariable UUID id, @RequestBody RunnerStep step) {
        jobs.addStep(householdId, id, step.text());
    }

    /** What a page asks and the brief does not say. The runner then looks at the status until nobody is asked any more. */
    @PutMapping("/{id}/questions")
    RunnerJobStatus ask(@AuthenticationPrincipal UUID householdId, @PathVariable UUID id, @RequestBody RunnerQuestions asked) {
        return questions.ask(householdId, id, asked);
    }

    /** What the member said since the last time. Each word comes once. */
    @PostMapping("/{id}/news")
    RunnerNews takeNews(@AuthenticationPrincipal UUID householdId, @PathVariable UUID id) {
        return new RunnerNews(questions.takeNews(householdId, id));
    }

    @PostMapping("/{id}/result")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void finish(@AuthenticationPrincipal UUID householdId, @PathVariable UUID id, @RequestBody RunnerResult result) {
        jobs.finish(householdId, id, result);
    }
}
