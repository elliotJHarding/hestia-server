package com.harding.hestia.entity.user;

import jakarta.persistence.*;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * A link that lets one person into one household, once. Only the hash of its code is stored.
 * After the person accepts it, it also remembers whether they finished the welcome steps.
 */
@Entity
public class HouseholdInvite {

    private static final Duration VALID_FOR = Duration.ofDays(7);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Column(nullable = false, unique = true, length = 64)
    private String codeHash;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @ManyToOne(optional = false)
    private AppUser invitedBy;

    /** True for the first member of a new household. False for a person who joins the inviter's own household. */
    @Column(nullable = false)
    private boolean opensHousehold;

    @Column(nullable = false)
    private Instant expiresAt;

    @ManyToOne
    private AppUser acceptedBy;

    private Instant welcomedAt;

    protected HouseholdInvite() {
    }

    public HouseholdInvite(FamilyGroup household, AppUser invitedBy, boolean opensHousehold, String codeHash, Instant now) {
        this.household = household;
        this.invitedBy = invitedBy;
        this.opensHousehold = opensHousehold;
        this.codeHash = codeHash;
        this.expiresAt = now.plus(VALID_FOR);
    }

    public boolean isOpen(Instant now) {
        return acceptedBy == null && now.isBefore(expiresAt);
    }

    public void acceptedBy(AppUser member) {
        this.acceptedBy = member;
    }

    public void welcomed(Instant now) {
        this.welcomedAt = now;
    }

    public FamilyGroup getHousehold() { return household; }
    public AppUser getInvitedBy() { return invitedBy; }
    public boolean opensHousehold() { return opensHousehold; }
    public Instant getExpiresAt() { return expiresAt; }
}
