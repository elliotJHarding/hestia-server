package com.harding.hestia.entity.area;

import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.service.crypto.EncryptedTextConverter;
import jakarta.persistence.*;
import org.hibernate.annotations.ColumnDefault;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Work that the household's runner does in a browser, for a todo or for a member's chat. The runner is an agent with a
 * browser and nothing else: it gets only the brief. A member read and approved it, or the job only looks things up.
 */
@Entity
@Table(indexes = @Index(name = "idx_web_job_household", columnList = "household_uuid"))
public class WebJob {

    /** Longer than any real job, with the member's turns. After it, the runner was lost. */
    static final Duration LONGEST = Duration.ofMinutes(45);

    public enum Status {
        /** The agent wrote it in a chat, and it starts when the member agrees. */
        OFFERED,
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

    /** Null for a job of a chat. */
    @ManyToOne
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Todo todo;

    /** Null for a job of a todo. A chat is private to its owner, and so is its job. */
    @ManyToOne
    @OnDelete(action = OnDeleteAction.CASCADE)
    private ChatConversation chat;

    /** It only looks things up: the runner refuses each sign-in and each final button. */
    @Column(nullable = false)
    @ColumnDefault("false")
    private boolean lookUp;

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

    private WebJob(FamilyGroup household, AppUser askedBy, String brief, Instant now) {
        this.household = household;
        this.askedBy = askedBy;
        this.brief = brief;
        this.askedAt = now;
    }

    public static WebJob forTodo(Todo todo, AppUser askedBy, String brief, Instant now) {
        WebJob job = new WebJob(todo.getHousehold(), askedBy, brief, now);
        job.todo = todo;
        return job;
    }

    /** It waits for the member's approval. */
    public static WebJob offeredIn(ChatConversation chat, String brief, boolean lookUp, Instant now) {
        WebJob job = new WebJob(chat.getOwner().getFamilyGroup(), chat.getOwner(), brief, now);
        job.chat = chat;
        job.lookUp = lookUp;
        job.status = Status.OFFERED;
        return job;
    }

    public void approve(Instant now) {
        status = Status.WAITING;
        askedAt = now;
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
    public ChatConversation getChat() { return chat; }
    public boolean isLookUp() { return lookUp; }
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
