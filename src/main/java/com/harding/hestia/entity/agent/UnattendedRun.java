package com.harding.hestia.entity.agent;

import com.harding.hestia.service.crypto.EncryptedTextConverter;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/** One time that the agent works with nobody watching. It is tried again when the agent fails or is not there. */
@MappedSuperclass
public abstract class UnattendedRun {

    public enum Status {
        RUNNING,
        /** The last try failed. The next one starts later. */
        RETRY,
        DONE,
        /** The agent failed each try. */
        FAILED,
        /** Hestia looked, and there was nothing for the agent to do. */
        SKIPPED
    }

    private static final int MAX_TRIES = 3;
    private static final int MAX_SUMMARY = 1_000;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    /** Counts the tries that reached the agent, from 1. */
    private int attempt;

    @Column(nullable = false)
    private Instant startedAt;

    @Column(name = "last_started_at", nullable = false)
    private Instant lastStartedAt;

    private Instant finishedAt;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String summary;

    /** True from the end of the run until the members' phones were told what they must know of it, if anything. */
    private boolean notificationDue;

    protected UnattendedRun() {
    }

    protected UnattendedRun(Instant now) {
        this.status = Status.RUNNING;
        this.attempt = 1;
        this.startedAt = now;
        this.lastStartedAt = now;
    }

    public abstract String a2aContextId();

    /** The household whose agent does the work. */
    public abstract UUID householdId();

    /** The agent returns the same task for the same id, so a try that a server restart stopped continues. */
    public String a2aMessageId() {
        return "%s-%d".formatted(a2aContextId(), attempt);
    }

    public void startAgain(Instant now) {
        status = Status.RUNNING;
        lastStartedAt = now;
    }

    public void done(String summary, Instant now) {
        this.summary = summary == null || summary.length() <= MAX_SUMMARY ? summary : summary.substring(0, MAX_SUMMARY - 1) + "…";
        finish(Status.DONE, now);
    }

    /** The agent took the task and did not finish it. A task that breaks the agent must not block the ones after it. */
    public void agentFailed(Instant now) {
        if (attempt == MAX_TRIES) {
            finish(Status.FAILED, now);
        } else {
            attempt++;
            status = Status.RETRY;
        }
    }

    /** Not a try: the agent never answered. The run waits until the agent is back. */
    public void agentUnreachable() {
        status = Status.RETRY;
    }

    protected void skip(Instant now) {
        status = Status.SKIPPED;
        finishedAt = now;
    }

    private void finish(Status end, Instant now) {
        status = end;
        finishedAt = now;
        // A failed run can also have added todos before it failed.
        notificationDue = true;
    }

    public void notified() {
        notificationDue = false;
    }

    public UUID getId() { return id; }
    public Status getStatus() { return status; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getLastStartedAt() { return lastStartedAt; }
    public String getSummary() { return summary; }
    public boolean isNotificationDue() { return notificationDue; }
}
