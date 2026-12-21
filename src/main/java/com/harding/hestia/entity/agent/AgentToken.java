package com.harding.hestia.entity.agent;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A static bearer token that the household's agent (OpenClaw) sends to the MCP endpoint.
 * The agent is not an AppUser and cannot log in. Only the SHA-256 hash of the token is stored.
 */
@Entity
@Table(indexes = @Index(name = "idx_agent_token_household", columnList = "household_uuid"))
public class AgentToken {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private AgentTokenClass tokenClass;

    @Column(nullable = false, unique = true, length = 64)
    private String tokenHash;

    @ManyToOne(optional = false)
    private AppUser createdBy;

    @Column(nullable = false)
    private OffsetDateTime createdAt;

    protected AgentToken() {
    }

    public AgentToken(FamilyGroup household, AgentTokenClass tokenClass, String tokenHash, AppUser createdBy) {
        this.household = household;
        this.tokenClass = tokenClass;
        this.tokenHash = tokenHash;
        this.createdBy = createdBy;
        this.createdAt = OffsetDateTime.now();
    }

    public UUID getId() {
        return id;
    }

    public FamilyGroup getHousehold() {
        return household;
    }

    public AgentTokenClass getTokenClass() {
        return tokenClass;
    }

    public AppUser getCreatedBy() {
        return createdBy;
    }

    public OffsetDateTime getCreatedAt() {
        return createdAt;
    }
}
