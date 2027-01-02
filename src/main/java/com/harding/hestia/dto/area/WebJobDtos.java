package com.harding.hestia.dto.area;

import com.harding.hestia.entity.area.JobQuestion;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonRawValue;
import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.dto.area.FactDtos.FactInput;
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
     * A job has a todo or a chat. turn is the runner's signed request, for the member who must take over. watch lets that member see the page while
     * the runner works. Both are null for everybody else, and then questions, which only that member answers, is empty.
     */
    public record WebJobView(UUID id, UUID todoId, UUID chatId, boolean lookUp, String brief, WebJob.Status status, String askedBy, Instant askedAt,
                             Instant endedAt, String result, boolean foundPart, @JsonRawValue String turn,
                             @JsonRawValue String watch, List<Step> steps, List<JobQuestion> questions) {
    }

    /** One thing that the browser did, in the runner's words. */
    public record Step(Instant at, String text) {
    }

    /** What the household's agent wrote for a job. The questions are for the member. */
    public record WebJobPlanView(State state, String brief, List<JobQuestion> questions) {
        public enum State { PREPARING, READY, FAILED }
    }

    /** lookedIn: where the agent looked before it left questions for the member. It makes the agent look first. */
    public record WebJobPlanInput(UUID planId, String brief, String doneWhen, List<JobQuestion> questions, String lookedIn) {
    }

    public record RunnerStep(String text) {
    }

    public record WebJobInput(String brief) {
    }

    /** Opens the live connection of one job, once. */
    public record LiveTicket(String ticket) {
    }

    /** From the agent, in the chat with this id. */
    public record ChatJobInput(UUID chatId, String brief, String doneWhen, Boolean onlyLooksUp) {
    }

    public record ChatJobStart(Outcome outcome) {
        /** QUEUED: the browser does another job first. */
        public enum Outcome { STARTED, QUEUED, NEEDS_APPROVAL }
    }

    /** said: what the member said in an earlier try of this job. Left out at the first try. */
    public record RunnerJob(UUID id, String brief, boolean lookUp, @JsonInclude(JsonInclude.Include.NON_NULL) String said) {
    }

    /** asking: the questions of the runner have no answer yet. hasNews: the member said something that the runner does not have. */
    public record RunnerJobStatus(WebJob.Status status, boolean asking, boolean hasNews) {
    }

    /**
     * @param foundPart it is not done, but the text has something that helps the member
     * @param paused    the member did not answer, and no final button was pressed for them, so the job can start again later
     * @param site      the host of the page that was open at the end, from the browser
     * @param facts     what a form can ask again, as an account of the member showed it
     */
    public record RunnerResult(boolean done, boolean foundPart, String text, boolean paused, String site, List<FactInput> facts) {
    }

    /** site is the host from the runner's browser. */
    public record RunnerQuestions(String site, List<JobQuestion> questions) {
    }

    /** The member's words, or null. */
    public record RunnerNews(String text) {
    }

    public record JobAnswersInput(List<JobAnswer> answers) {
        /** answer is blank when the member skipped the question. */
        public record JobAnswer(String question, String answer) {
        }
    }

    /** What the household's agent found for the questions of a job. */
    public record FoundAnswersInput(UUID checkId, List<FoundAnswer> answers, String notification) {
        /**
         * @param number  of the question in the task, from 1
         * @param because where a member reads what the answer is based on
         */
        public record FoundAnswer(Integer number, List<String> answer, boolean memberSaid, String because) {
        }
    }

    public record ToldJob(Outcome outcome) {
        public enum Outcome { TOLD, CARRIES_ON }
    }

    public record RunnerTurn(JsonNode turn) {
    }
}
