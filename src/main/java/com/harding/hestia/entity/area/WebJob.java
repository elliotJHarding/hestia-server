package com.harding.hestia.entity.area;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.service.crypto.EncryptedTextConverter;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Work for a todo that the household's runner does in a browser. The runner is an agent with a browser and nothing
 * else: it gets only the brief, which a member read and approved.
 */
@Entity
@Table(indexes = @Index(name = "idx_web_job_household", columnList = "household_uuid"))
public class WebJob {

    /** Longer than any real job, with the member's turns. After it, the runner was lost. */
    static final Duration LONGEST = Duration.ofMinutes(45);

    public enum Status {
        /** For the runner to take it. */
        WAITING,
        WORKING,
        /** The member must take over the page, for example to sign in or to pay. */
        NEEDS_MEMBER,
        DONE,
        FAILED,
        /** A member stopped it. */
        STOPPED;

        public boolean isActive() {
            return this == WAITING || this == WORKING || this == NEEDS_MEMBER;
        }
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @ManyToOne(optional = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Todo todo;

    /** The member who gets the runner's requests. Only this member can take over the page. */
    @ManyToOne(optional = false)
    private AppUser askedBy;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text", nullable = false)
    private String brief;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.WAITING;

    /** The runner's signed request for the member's turn. Hestia passes it on, and cannot change it. */
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String turn;

    /** Like the turn, but only to look at the page while the runner works. */
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String watch;

    /** What the browser did, one step on each line: the time in milliseconds, a space, and the words. */
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String steps;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String result;

    @Column(nullable = false)
    private Instant askedAt;
    private Instant startedAt;
    private Instant endedAt;

    protected WebJob() {
    }

    public WebJob(Todo todo, AppUser askedBy, String brief, Instant now) {
        this.household = todo.getHousehold();
        this.todo = todo;
        this.askedBy = askedBy;
        this.brief = brief;
        this.askedAt = now;
    }

    public void start(Instant now) {
        status = Status.WORKING;
        startedAt = now;
    }

    public void needMember(String signedTurn) {
        status = Status.NEEDS_MEMBER;
        turn = signedTurn;
    }

    public void goOn() {
        status = Status.WORKING;
        turn = null;
    }

    public void letMemberWatch(String signedWatch) {
        watch = signedWatch;
    }

    public void addStep(String text, Instant now) {
        String step = now.toEpochMilli() + " " + text;
        steps = steps == null ? step : steps + "\n" + step;
    }

    public void end(Status how, String what, Instant now) {
        status = how;
        turn = null;
        watch = null;
        result = what;
        endedAt = now;
    }

    public boolean isLost(Instant now) {
        return status.isActive() && (startedAt == null ? askedAt : startedAt).plus(LONGEST).isBefore(now);
    }

    public UUID getId() { return id; }
    public FamilyGroup getHousehold() { return household; }
    public Todo getTodo() { return todo; }
    public AppUser getAskedBy() { return askedBy; }
    public String getBrief() { return brief; }
    public Status getStatus() { return status; }
    public String getTurn() { return turn; }
    public String getWatch() { return watch; }
    public List<String> getSteps() { return steps == null ? List.of() : steps.lines().toList(); }
    public String getResult() { return result; }
    public Instant getAskedAt() { return askedAt; }
    public Instant getEndedAt() { return endedAt; }
}
