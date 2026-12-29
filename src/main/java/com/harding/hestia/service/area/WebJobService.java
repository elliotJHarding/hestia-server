package com.harding.hestia.service.area;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.dto.area.WebJobDtos.*;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.area.WebJob;
import com.harding.hestia.entity.area.WebJob.Status;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.AgentTokenRepository;
import com.harding.hestia.repository.TodoRepository;
import com.harding.hestia.repository.WebJobRepository;
import com.harding.hestia.service.push.PushNotifications;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.harding.hestia.service.area.Fields.optionalLong;
import static com.harding.hestia.service.area.Fields.requiredLong;

/**
 * Gives a todo to the household's runner. The runner fetches its jobs, so nothing on the household's own network is
 * public. It does one job at a time.
 */
@Service
public class WebJobService {

    private static final Duration SHOWN = Duration.ofDays(30);
    private static final int LONGEST_TURN = 4_000;
    private static final String LOST = "Hestia lost its browser before it finished. Try again.";

    private final WebJobRepository jobs;
    private final TodoRepository todos;
    private final AgentTokenRepository tokens;
    private final Households households;
    private final PushNotifications notifications;

    public WebJobService(WebJobRepository jobs, TodoRepository todos, AgentTokenRepository tokens, Households households,
                         PushNotifications notifications) {
        this.jobs = jobs;
        this.todos = todos;
        this.tokens = tokens;
        this.households = households;
        this.notifications = notifications;
    }

    /** The newest job of each todo. */
    @Transactional
    public WebJobs list(AppUser member) {
        FamilyGroup household = households.get(member.getFamilyGroup().getUuid());
        Instant now = Instant.now();
        Set<UUID> seen = new HashSet<>();
        List<WebJobView> newest = jobs.findAllByHouseholdAndAskedAtAfterOrderByAskedAtDesc(household, now.minus(SHOWN)).stream()
                .filter(job -> seen.add(job.getTodo().getId()))
                .peek(job -> endIfLost(job, now))
                .map(job -> view(job, member))
                .toList();
        return new WebJobs(hasRunner(household), newest);
    }

    /** The member approves the brief: it is all that the runner gets. */
    @Transactional
    public WebJobView ask(AppUser member, UUID todoId, String brief) {
        FamilyGroup household = households.get(member.getFamilyGroup().getUuid());
        Todo todo = todos.findByIdAndHousehold(todoId, household).filter(Todo::isOpen)
                .orElseThrow(() -> new ItemNotFoundException("The household has no open todo " + todoId + "."));
        if (!hasRunner(household)) {
            throw new IllegalArgumentException("Hestia has no browser yet. Connect one first.");
        }
        Instant now = Instant.now();
        boolean busy = jobs.findAllByHouseholdOrderByAskedAt(household).stream()
                .filter(job -> job.getTodo().getId().equals(todoId))
                .peek(job -> endIfLost(job, now))
                .anyMatch(job -> job.getStatus().isActive());
        if (busy) {
            throw new IllegalArgumentException("Hestia already works on this todo.");
        }
        return view(jobs.save(new WebJob(todo, member, requiredLong("brief", brief), now)), member);
    }

    /** Any member can stop a job. */
    @Transactional
    public WebJobView stop(AppUser member, UUID id) {
        WebJob job = find(member.getFamilyGroup().getUuid(), id);
        if (job.getStatus().isActive()) {
            job.end(Status.STOPPED, null, Instant.now());
        }
        return view(job, member);
    }

    /** True when this member must now take over the page. */
    @Transactional(readOnly = true)
    public boolean isTurnOf(AppUser member, UUID id) {
        WebJob job = find(member.getFamilyGroup().getUuid(), id);
        return job.getStatus() == Status.NEEDS_MEMBER && isAsker(job, member);
    }

    @Transactional(readOnly = true)
    public boolean needsMember(UUID householdId, UUID id) {
        return find(householdId, id).getStatus() == Status.NEEDS_MEMBER;
    }

    /** The runner does one job at a time, so a job that still runs when it asks for the next one was lost. */
    @Transactional
    public Optional<RunnerJob> takeNext(UUID householdId) {
        Instant now = Instant.now();
        List<WebJob> active = jobs.findAllByHouseholdOrderByAskedAt(households.get(householdId)).stream()
                .peek(job -> endIfLost(job, now))
                .filter(job -> job.getStatus().isActive()).toList();
        active.stream().filter(job -> job.getStatus() != Status.WAITING).forEach(job -> job.end(Status.FAILED, LOST, now));
        Optional<WebJob> next = active.stream().filter(job -> job.getStatus() == Status.WAITING).findFirst();
        next.ifPresent(job -> job.start(now));
        return next.map(job -> new RunnerJob(job.getId(), job.getBrief()));
    }

    @Transactional(readOnly = true)
    public RunnerJobStatus statusOf(UUID householdId, UUID id) {
        return new RunnerJobStatus(find(householdId, id).getStatus());
    }

    /** The runner asks for the member. The turn is signed for the member's phone, so Hestia only checks its size. */
    @Transactional
    public RunnerJobStatus needMember(UUID householdId, UUID id, JsonNode turn) {
        WebJob job = find(householdId, id);
        if (turn == null || !turn.isObject() || turn.toString().length() > LONGEST_TURN) {
            throw new IllegalArgumentException("turn must be a signed request.");
        }
        if (job.getStatus() == Status.WORKING) {
            job.needMember(turn.toString());
            notifications.webJobNeedsMember(job.getAskedBy(), job.getTodo().getId());
        }
        return new RunnerJobStatus(job.getStatus());
    }

    @Transactional
    public RunnerJobStatus goOn(UUID householdId, UUID id) {
        WebJob job = find(householdId, id);
        if (job.getStatus() == Status.NEEDS_MEMBER) {
            job.goOn();
        }
        return new RunnerJobStatus(job.getStatus());
    }

    @Transactional
    public void finish(UUID householdId, UUID id, RunnerResult result) {
        WebJob job = find(householdId, id);
        // A member can stop the job while the runner writes its result.
        if (job.getStatus().isActive()) {
            job.end(result.done() ? Status.DONE : Status.FAILED, optionalLong("text", result.text()), Instant.now());
            notifications.webJobEnded(job.getAskedBy(), job.getTodo().getId(), result.done());
        }
    }

    private boolean hasRunner(FamilyGroup household) {
        return tokens.findAllByHouseholdOrderByCreatedAt(household).stream()
                .anyMatch(token -> token.getTokenClass() == AgentTokenClass.RUNNER);
    }

    private static void endIfLost(WebJob job, Instant now) {
        if (job.isLost(now)) {
            job.end(Status.FAILED, LOST, now);
        }
    }

    private WebJob find(UUID householdId, UUID id) {
        return jobs.findByIdAndHousehold(id, households.get(householdId))
                .orElseThrow(() -> new ItemNotFoundException("The household has no web job " + id + "."));
    }

    private static boolean isAsker(WebJob job, AppUser member) {
        return job.getAskedBy().getId().equals(member.getId());
    }

    private static WebJobView view(WebJob job, AppUser member) {
        return new WebJobView(job.getId(), job.getTodo().getId(), job.getBrief(), job.getStatus(),
                job.getAskedBy().shortName(), job.getAskedAt(), job.getEndedAt(), job.getResult(),
                isAsker(job, member) ? job.getTurn() : null);
    }
}
