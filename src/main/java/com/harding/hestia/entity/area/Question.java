package com.harding.hestia.entity.area;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.time.Instant;
import java.util.UUID;

/**
 * Something that Hestia asks the household outside a chat. It stays stored after the answer: the answer is then a
 * fact from a member, and the agent cannot ask about the same topic again.
 */
@Entity
@Table(indexes = @Index(name = "ix_question_household", columnList = "household_uuid"))
public class Question {

    public enum Kind {
        /** One answer, from evidence that a member can check. */
        CHOICE,
        /** Allergies and foods to avoid. Hestia always asks this directly, and a member can pick several answers. */
        FOOD_RULES
    }

    public enum Status {
        WAITING, ANSWERED,
        /** A member does not want this question. */
        ENDED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    /** The one member that the question is for, or null when it is for the household. */
    @ManyToOne
    private AppUser member;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;

    /** What the question settles, like "meals.shop-day". Hestia asks a topic once. */
    @Column(nullable = false, length = 60)
    private String topic;

    @Column(nullable = false)
    private String text;

    /** One line that says what the question is based on, like "Based on your last 10 shops". Null for FOOD_RULES. */
    private String evidence;

    @Convert(converter = QuestionContentConverter.class)
    @JdbcTypeCode(SqlTypes.LONG32VARCHAR)
    @Column(nullable = false)
    private QuestionContent content;

    /** What Hestia assumes until a member answers. */
    @Column(nullable = false)
    private String guess;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.WAITING;

    @Column(nullable = false)
    private Instant askedAt = Instant.now();

    @Column(length = 2000)
    private String answer;

    /** The name of the member who answered or ended the question. */
    private String decidedBy;
    private Instant decidedAt;

    protected Question() {
    }

    public Question(FamilyGroup household, AppUser member, Kind kind, String topic, String text,
                    String evidence, QuestionContent content, String guess) {
        this.household = household;
        this.member = member;
        this.kind = kind;
        this.topic = topic;
        this.text = text;
        this.evidence = evidence;
        this.content = content;
        this.guess = guess;
    }

    public void answer(String answer, String memberName) {
        decide(Status.ANSWERED, answer, memberName);
    }

    public void end(String memberName) {
        decide(Status.ENDED, null, memberName);
    }

    private void decide(Status status, String answer, String memberName) {
        this.status = status;
        this.answer = answer;
        this.decidedBy = memberName;
        this.decidedAt = Instant.now();
    }

    /** A question for one member is about their own calendar or inbox, so nobody else sees it. */
    public boolean isFor(AppUser reader) {
        return member == null || member.getId().equals(reader.getId());
    }

    public UUID getId() { return id; }
    public AppUser getMember() { return member; }
    public Kind getKind() { return kind; }
    public String getTopic() { return topic; }
    public String getText() { return text; }
    public String getEvidence() { return evidence; }
    public QuestionContent getContent() { return content; }
    public String getGuess() { return guess; }
    public Status getStatus() { return status; }
    public Instant getAskedAt() { return askedAt; }
    public String getAnswer() { return answer; }
    public String getDecidedBy() { return decidedBy; }
    public Instant getDecidedAt() { return decidedAt; }
}
