package com.harding.hestia.entity.preference;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.service.crypto.EncryptedTextConverter;
import jakarta.persistence.*;
import java.time.Instant;
import java.util.UUID;

/**
 * How the household, or one member, likes things, like "No mushrooms in meals". It goes into the agent's tasks, so an
 * email must never make one: the agent keeps only what a member tells it, and suggests the rest for a member to accept.
 */
@Entity
@Table(indexes = @Index(name = "ix_preference_household", columnList = "household_uuid"))
public class Preference {

    public enum Status {
        /** The agent thinks so. It has no effect until a member accepts it. */
        SUGGESTED,
        KEPT,
        /** A member turned it down or removed it. Only its topic stays, so that the agent does not suggest it again. */
        NOT_WANTED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    /** The one member that it is for, and who sees it. Null when it is for the household. */
    @ManyToOne
    private AppUser member;

    /** What it settles, like "meals.mushrooms". One topic has one kept preference for the same member. */
    @Column(nullable = false, length = 60)
    private String topic;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String text;

    /** Why the agent thinks so, like "Emma said so in a chat". */
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String basis;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false)
    private Instant createdAt = Instant.now();
    @Column(nullable = false)
    private Instant changedAt = createdAt;

    protected Preference() {
    }

    public Preference(FamilyGroup household, AppUser member, String topic, String text, String basis, Status status) {
        this.household = household;
        this.member = member;
        this.topic = topic;
        this.text = text;
        this.basis = basis;
        this.status = status;
    }

    public void keep(String text, String basis) {
        this.text = text;
        this.basis = basis;
        changeTo(Status.KEPT);
    }

    public void notWanted() {
        text = null;
        basis = null;
        changeTo(Status.NOT_WANTED);
    }

    private void changeTo(Status status) {
        this.status = status;
        changedAt = Instant.now();
    }

    /** A preference for one member can hold what they told Hestia in a chat, so nobody else sees it. */
    public boolean isFor(AppUser reader) {
        return member == null || member.getId().equals(reader.getId());
    }

    public boolean is(Status status) {
        return this.status == status;
    }

    public UUID getId() { return id; }
    public AppUser getMember() { return member; }
    public String getTopic() { return topic; }
    public String getText() { return text; }
    public String getBasis() { return basis; }
    public Status getStatus() { return status; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getChangedAt() { return changedAt; }
}
