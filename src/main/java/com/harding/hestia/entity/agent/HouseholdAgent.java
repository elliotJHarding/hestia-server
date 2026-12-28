package com.harding.hestia.entity.agent;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.service.agent.AgentConnection;
import com.harding.hestia.service.crypto.EncryptedTextConverter;
import jakarta.persistence.*;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;

/**
 * The household's own agent, wherever the household runs it. It gets here in three steps: a member makes a pairing
 * code, the agent changes the code for its keys, and the agent (or the member) gives its address. Hestia then checks
 * the connection, and uses it only after every check has passed.
 */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(name = "uk_household_agent_household", columnNames = "household_uuid"))
public class HouseholdAgent {

    private static final Duration PAIRING_VALID_FOR = Duration.ofHours(1);

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Column(unique = true, length = 64)
    private String pairingCodeHash;
    private Instant pairingExpiresAt;

    /** Who made the code. The agent's token gets their name. */
    @ManyToOne
    private AppUser pairedBy;

    /** The token that the agent uses on Hestia's tools. Null until the agent has its keys. */
    private UUID agentTokenId;

    /** The key that Hestia uses on the agent. */
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String a2aToken;

    private String a2aUrl;

    /** One run of the checks. A result of an older run does not count. */
    private UUID checkRun;
    private Instant checkStartedAt;

    /** The check that runs now, or that failed. Null before the first run, and when all have passed. */
    @Enumerated(EnumType.STRING)
    private AgentCheck currentCheck;

    /** What is wrong, in words for the member. Null when nothing is. */
    @Column(length = 500)
    private String problem;

    /** The run that the agent confirmed with Hestia's tools. */
    private UUID confirmedRun;

    /** When every check passed. Null when Hestia must not use the agent. */
    private Instant connectedAt;

    protected HouseholdAgent() {
    }

    public HouseholdAgent(FamilyGroup household) {
        this.household = household;
    }

    /** The old connection keeps working until the agent uses the code. */
    public void startPairing(AppUser member, String codeHash, Instant now) {
        pairedBy = member;
        pairingCodeHash = codeHash;
        pairingExpiresAt = now.plus(PAIRING_VALID_FOR);
    }

    public boolean isPairing(Instant now) {
        return pairingCodeHash != null && now.isBefore(pairingExpiresAt);
    }

    /** Ends the pairing code and everything from the connection before. */
    public void giveKeys(UUID agentTokenId, String a2aToken) {
        pairingCodeHash = null;
        pairingExpiresAt = null;
        this.agentTokenId = agentTokenId;
        this.a2aToken = a2aToken;
        a2aUrl = null;
        checkRun = null;
        currentCheck = null;
        problem = null;
        connectedAt = null;
    }

    public boolean hasKeys() {
        return a2aToken != null;
    }

    public void answersAt(String a2aUrl) {
        this.a2aUrl = a2aUrl;
        connectedAt = null;
    }

    public UUID startChecks(Instant now) {
        checkRun = UUID.randomUUID();
        checkStartedAt = now;
        currentCheck = AgentCheck.values()[0];
        problem = null;
        return checkRun;
    }

    public void checking(AgentCheck check) {
        currentCheck = check;
    }

    public void failed(String problem) {
        this.problem = problem;
        connectedAt = null;
    }

    public void passed(Instant now) {
        currentCheck = null;
        problem = null;
        connectedAt = now;
    }

    public void confirm() {
        confirmedRun = checkRun;
    }

    public boolean isConfirmed() {
        return checkRun != null && checkRun.equals(confirmedRun);
    }

    public AgentConnection connection() {
        return new AgentConnection(a2aUrl, a2aToken);
    }

    public FamilyGroup getHousehold() { return household; }
    public AppUser getPairedBy() { return pairedBy; }
    public Instant getPairingExpiresAt() { return pairingExpiresAt; }
    public UUID getAgentTokenId() { return agentTokenId; }
    public String getA2aUrl() { return a2aUrl; }
    public UUID getCheckRun() { return checkRun; }
    public Instant getCheckStartedAt() { return checkStartedAt; }
    public AgentCheck getCurrentCheck() { return currentCheck; }
    public String getProblem() { return problem; }
    public Instant getConnectedAt() { return connectedAt; }
}
