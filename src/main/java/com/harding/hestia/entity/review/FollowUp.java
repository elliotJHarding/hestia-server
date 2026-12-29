package com.harding.hestia.entity.review;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.service.crypto.EncryptedTextConverter;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * Something that Hestia comes back to: a thing to find out, like "Is the Fiat insured?", or a thing to remind a member
 * of. Hestia chooses the day. Each agent run starts with no memory of the last one, so it stays here. A todo is work
 * for a member; a follow-up is work for Hestia.
 */
@Entity
@Table(indexes = @Index(name = "ix_follow_up_household", columnList = "household_uuid"))
public class FollowUp {

    public enum Status {
        OPEN,
        /** Hestia found it out, reminded the member, or gave it to a member as a question or a todo. */
        CLOSED,
        /** A member told Hestia. */
        ANSWERED,
        /** A member does not want Hestia to come back to this. */
        ENDED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    /** The one member that it is for, or null when it is for the household. */
    @ManyToOne
    private AppUser member;

    /** What it settles, like "insurance.fiat-cover". One topic has one open follow-up for the same member. */
    @Column(nullable = false, length = 60)
    private String topic;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(nullable = false, columnDefinition = "text")
    private String question;

    /** Why Hestia comes back to it, and what it found until now. */
    @Convert(converter = EncryptedTextConverter.class)
    @Column(nullable = false, columnDefinition = "text")
    private String basis;

    @Column(nullable = false)
    private LocalDate lookOn;

    /** How many times Hestia looked again with no result. */
    private int looks;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.OPEN;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String result;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();
    private Instant closedAt;
    private String closedBy;

    protected FollowUp() {
    }

    public FollowUp(FamilyGroup household, AppUser member, String topic, String question, String basis, LocalDate lookOn) {
        this.household = household;
        this.member = member;
        this.topic = topic;
        this.question = question;
        this.basis = basis;
        this.lookOn = lookOn;
    }

    /** The same thing on a later day, for what comes back, like a yearly payment. */
    public FollowUp nextOn(LocalDate day) {
        return new FollowUp(household, member, topic, question, basis, day);
    }

    public void lookedWithNoResult(String basis, LocalDate lookOn) {
        this.basis = basis;
        this.lookOn = lookOn;
        looks++;
    }

    public void close(Status status, String result, String by) {
        this.status = status;
        this.result = result;
        this.closedBy = by;
        this.closedAt = Instant.now();
    }

    /** A follow-up for one member can hold what they told Hestia in a chat, so nobody else sees it. */
    public boolean isFor(AppUser reader) {
        return member == null || member.getId().equals(reader.getId());
    }

    public boolean isOpen() {
        return status == Status.OPEN;
    }

    public UUID getId() { return id; }
    public AppUser getMember() { return member; }
    public String getTopic() { return topic; }
    public String getQuestion() { return question; }
    public String getBasis() { return basis; }
    public LocalDate getLookOn() { return lookOn; }
    public int getLooks() { return looks; }
    public Status getStatus() { return status; }
    public String getResult() { return result; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getClosedAt() { return closedAt; }
    public String getClosedBy() { return closedBy; }
}
