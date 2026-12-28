package com.harding.hestia.entity.mail;

import com.harding.hestia.service.crypto.EncryptedTextConverter;
import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * One batch of a member's new mail that the agent goes through with nobody watching. The member sees each
 * triage, with the agent's summary, in the app.
 */
@Entity
@Table(indexes = @Index(name = "idx_mail_triage_member", columnList = "member_id, last_started_at"))
public class MailTriage {

    public enum Status {
        RUNNING,
        /** The last try failed. The next one starts after the triage interval. */
        RETRY,
        DONE,
        /** The agent failed each try. */
        FAILED
    }

    private static final int MAX_TRIES = 3;
    private static final int MAX_SUMMARY = 1_000;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "member_id")
    private AppUser member;

    private int mailCount;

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

    /** True from the end of the triage until the member's phone was told of its urgent todos, if any. */
    private boolean notificationDue;

    protected MailTriage() {
    }

    public MailTriage(AppUser member, int mailCount, Instant now) {
        this.member = member;
        this.mailCount = mailCount;
        this.status = Status.RUNNING;
        this.attempt = 1;
        this.startedAt = now;
        this.lastStartedAt = now;
    }

    public void startAgain(Instant now) {
        status = Status.RUNNING;
        lastStartedAt = now;
    }

    public void done(String summary, Instant now) {
        this.summary = summary == null || summary.length() <= MAX_SUMMARY ? summary : summary.substring(0, MAX_SUMMARY - 1) + "…";
        finish(Status.DONE, now);
    }

    /** The agent took the task and did not finish it. Mail that breaks the agent must not block the mail after it. */
    public void agentFailed(Instant now) {
        if (attempt == MAX_TRIES) {
            finish(Status.FAILED, now);
        } else {
            attempt++;
            status = Status.RETRY;
        }
    }

    /** Not a try: the agent never answered. The batch waits until the agent is back, however long that takes. */
    public void agentUnreachable() {
        status = Status.RETRY;
    }

    private void finish(Status end, Instant now) {
        status = end;
        finishedAt = now;
        // A failed triage can also have added todos before it failed.
        notificationDue = true;
    }

    public void notified() {
        notificationDue = false;
    }

    public String a2aContextId() {
        return "hestia-triage-" + id;
    }

    /** The agent returns the same task for the same id, so a try that a server restart stopped continues. */
    public String a2aMessageId() {
        return "hestia-triage-%s-%d".formatted(id, attempt);
    }

    public UUID getId() { return id; }
    public AppUser getMember() { return member; }
    public int getMailCount() { return mailCount; }
    public Status getStatus() { return status; }
    public Instant getStartedAt() { return startedAt; }
    public Instant getLastStartedAt() { return lastStartedAt; }
    public String getSummary() { return summary; }
}
