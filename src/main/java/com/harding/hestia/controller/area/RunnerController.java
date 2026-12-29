package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.WebJobDtos.*;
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

    public RunnerController(WebJobService jobs) {
        this.jobs = jobs;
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

    @PostMapping("/{id}/result")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void finish(@AuthenticationPrincipal UUID householdId, @PathVariable UUID id, @RequestBody RunnerResult result) {
        jobs.finish(householdId, id, result);
    }
}
