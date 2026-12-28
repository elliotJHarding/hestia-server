package com.harding.hestia.service.agent;

import com.harding.hestia.config.McpServerConfig;
import com.harding.hestia.entity.agent.AgentCheck;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.agent.HouseholdAgent;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.AgentTokenRepository;
import com.harding.hestia.repository.HouseholdAgentRepository;
import com.harding.hestia.service.agent.AgentTokenService.IssuedToken;
import com.harding.hestia.service.crypto.Secrets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Connects a household to its own agent, wherever that runs. HouseholdAgent describes the steps. */
@Service
public class AgentConnections {

    /** Longer than all checks together. After it, a run without a result was lost, for example in a restart. */
    private static final Duration CHECKS_TAKE_AT_MOST = Duration.ofMinutes(8);

    private final HouseholdAgentRepository agents;
    private final AgentTokenService tokens;
    private final AgentTokenRepository tokenRepository;
    private final PublicAddresses addresses;
    private final ApplicationEventPublisher events;
    private final String apiUrl;

    public AgentConnections(HouseholdAgentRepository agents, AgentTokenService tokens, AgentTokenRepository tokenRepository,
                            PublicAddresses addresses, ApplicationEventPublisher events,
                            @Value("${hestia.web-url}") String webUrl,
                            @Value("${server.servlet.context-path:}") String contextPath) {
        this.agents = agents;
        this.tokens = tokens;
        this.tokenRepository = tokenRepository;
        this.addresses = addresses;
        this.events = events;
        this.apiUrl = webUrl + contextPath;
    }

    /** NONE, then WAITING for the agent to use the code, then SETTING_UP until its address arrives. */
    public enum State { NONE, WAITING, SETTING_UP, CHECKING, CONNECTED, FAILED }

    public enum CheckState { WAITING, RUNNING, PASSED, FAILED }

    public record CheckView(AgentCheck check, CheckState state) {
    }

    /** problem: what is wrong, for the member. */
    public record AgentView(State state, String address, List<CheckView> checks, String problem, Instant connectedAt) {
        static final AgentView NONE = new AgentView(State.NONE, null, List.of(), null, null);
    }

    /** The code shows only once. message is what the member gives to their agent. */
    public record Pairing(String code, String setupUrl, String message, Instant expiresAt) {
    }

    /** What the agent needs, shown once: Hestia's tools with their token, and the key that Hestia will send. */
    public record AgentKeys(String toolsUrl, String toolsToken, String hestiaKey, String addressUrl) {
    }

    /** The checks start after the transaction has stored the address. */
    public record ChecksRequested(UUID run) {
    }

    @Transactional(readOnly = true)
    public AgentView of(AppUser member) {
        return agents.findByHousehold(householdOf(member).getUuid()).map(AgentConnections::view).orElse(AgentView.NONE);
    }

    @Transactional
    public Pairing startPairing(AppUser member) {
        FamilyGroup household = householdOf(member);
        HouseholdAgent agent = agents.lockByHousehold(household.getUuid()).orElseGet(() -> new HouseholdAgent(household));
        String code = Secrets.random();
        agent.startPairing(member, Secrets.hash(code), Instant.now());
        agents.save(agent);
        String setupUrl = apiUrl + "/agent-setup";
        return new Pairing(code, setupUrl, """
                Please connect yourself to Hestia, my household app. Read %s and follow it, with this pairing code: %s
                The code works once, for an hour. Show me what you will change before you change it."""
                .formatted(setupUrl, code), agent.getPairingExpiresAt());
    }

    /** Changes a pairing code for the keys. The keys of the connection before stop working. */
    @Transactional
    public AgentKeys keysFor(String code) {
        HouseholdAgent agent = agents.lockByPairingCodeHash(Secrets.hash(code == null ? "" : code.strip()))
                .filter(found -> found.isPairing(Instant.now()))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND,
                        "This pairing code does not work any more. Ask the member for a new one from Hestia."));
        forgetToken(agent);
        IssuedToken toolsToken = tokens.issue(agent.getHousehold(), AgentTokenClass.MAIN, agent.getPairedBy());
        String hestiaKey = Secrets.random();
        agent.giveKeys(toolsToken.token().getId(), hestiaKey);
        return new AgentKeys(apiUrl + McpServerConfig.MAIN_PATH, toolsToken.secret(), hestiaKey, apiUrl + "/agent/address");
    }

    /** From a member who set the agent up by hand. */
    @Transactional
    public AgentView answersAt(AppUser member, String url) {
        return answersAt(householdOf(member).getUuid(), url);
    }

    /** From the agent itself. The checks then start. */
    @Transactional
    public AgentView answersAt(UUID householdId, String url) {
        HouseholdAgent agent = agents.lockByHousehold(householdId)
                .filter(HouseholdAgent::hasKeys)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Use the pairing code first."));
        try {
            agent.answersAt(addresses.require(url == null ? "" : url).toString());
        } catch (IllegalArgumentException e) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, e.getMessage());
        }
        return startChecks(agent);
    }

    @Transactional
    public AgentView checkAgain(AppUser member) {
        return startChecks(agents.lockByHousehold(householdOf(member).getUuid())
                .filter(agent -> agent.getA2aUrl() != null)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.CONFLICT, "Connect your agent first.")));
    }

    @Transactional
    public void disconnect(AppUser member) {
        agents.lockByHousehold(householdOf(member).getUuid()).ifPresent(agent -> {
            forgetToken(agent);
            agents.delete(agent);
        });
    }

    /** The agent calls this through Hestia's tools, during the last check. */
    @Transactional
    public void confirm(UUID householdId, UUID tokenId, String code) {
        HouseholdAgent agent = agents.lockByHousehold(householdId)
                .filter(found -> tokenId.equals(found.getAgentTokenId()))
                .filter(found -> found.getCheckRun() != null && found.getCheckRun().toString().equals(code))
                .orElseThrow(() -> new IllegalArgumentException("Hestia is not waiting for this code."));
        agent.confirm();
    }

    private AgentView startChecks(HouseholdAgent agent) {
        events.publishEvent(new ChecksRequested(agent.startChecks(Instant.now())));
        return view(agent);
    }

    private void forgetToken(HouseholdAgent agent) {
        if (agent.getAgentTokenId() != null) {
            tokenRepository.findById(agent.getAgentTokenId()).ifPresent(tokenRepository::delete);
        }
    }

    private static AgentView view(HouseholdAgent agent) {
        boolean lost = agent.getCurrentCheck() != null && agent.getProblem() == null
                && agent.getCheckStartedAt().plus(CHECKS_TAKE_AT_MOST).isBefore(Instant.now());
        String problem = lost ? "The checks didn’t finish. Please run them again." : agent.getProblem();
        State state = stateOf(agent, problem);
        return new AgentView(state, agent.getA2aUrl(), checksOf(agent, state), problem, agent.getConnectedAt());
    }

    private static State stateOf(HouseholdAgent agent, String problem) {
        if (agent.isPairing(Instant.now())) return State.WAITING;
        if (problem != null) return State.FAILED;
        if (agent.getCurrentCheck() != null) return State.CHECKING;
        if (agent.getConnectedAt() != null) return State.CONNECTED;
        return agent.hasKeys() ? State.SETTING_UP : State.NONE;
    }

    private static List<CheckView> checksOf(HouseholdAgent agent, State state) {
        if (agent.getCheckRun() == null) {
            return List.of();
        }
        return Arrays.stream(AgentCheck.values()).map(check -> new CheckView(check, stateOf(check, agent, state))).toList();
    }

    private static CheckState stateOf(AgentCheck check, HouseholdAgent agent, State state) {
        AgentCheck current = agent.getCurrentCheck();
        if (current == null || check.compareTo(current) < 0) return CheckState.PASSED;
        if (check.compareTo(current) > 0) return CheckState.WAITING;
        return state == State.FAILED ? CheckState.FAILED : CheckState.RUNNING;
    }

    private static FamilyGroup householdOf(AppUser member) {
        if (member.getFamilyGroup() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Join a household before you connect an agent.");
        }
        return member.getFamilyGroup();
    }
}
