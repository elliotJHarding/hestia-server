package com.harding.hestia.dto.area;

import com.harding.hestia.entity.area.JobQuestion;
import com.fasterxml.jackson.annotation.JsonRawValue;
import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.entity.area.WebJob;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Work that the household's runner does in a browser: what the app sees, and what the runner sees. */
public final class WebJobDtos {

    private WebJobDtos() {
    }

    /** available is false until the household has a runner. */
    public record WebJobs(boolean available, List<WebJobView> jobs) {
    }

    /**
     * turn is the runner's signed request, for the member who must take over. watch lets that member see the page while
     * the runner works. Both are null for everybody else.
     */
    public record WebJobView(UUID id, UUID todoId, String brief, WebJob.Status status, String askedBy, Instant askedAt,
                             Instant endedAt, String result, @JsonRawValue String turn,
                             @JsonRawValue String watch, List<Step> steps) {
    }

    /** One thing that the browser did, in the runner's words. */
    public record Step(Instant at, String text) {
    }

    /** What the household's agent wrote for a job. The questions are for the member. */
    public record WebJobPlanView(State state, String brief, List<JobQuestion> questions) {
        public enum State { PREPARING, READY, FAILED }
    }

    public record WebJobPlanInput(UUID planId, String brief, List<JobQuestion> questions) {
    }

    public record RunnerStep(String text) {
    }

    public record WebJobInput(String brief) {
    }

    /** Opens the live connection of one job, once. */
    public record LiveTicket(String ticket) {
    }

    public record RunnerJob(UUID id, String brief) {
    }

    public record RunnerJobStatus(WebJob.Status status) {
    }

    public record RunnerResult(boolean done, String text) {
    }

    public record RunnerTurn(JsonNode turn) {
    }
}
