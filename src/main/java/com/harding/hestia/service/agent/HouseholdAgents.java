package com.harding.hestia.service.agent;

import com.harding.hestia.entity.agent.HouseholdAgent;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.HouseholdAgentRepository;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/**
 * Finds the agent that serves a household. A household with no agent of its own gets none: another household's agent
 * would answer from that household's mail and data.
 */
@Component
public class HouseholdAgents {

    private final HouseholdAgentRepository agents;

    public HouseholdAgents(HouseholdAgentRepository agents) {
        this.agents = agents;
    }

    public boolean serves(UUID householdId) {
        return agents.findConnected(householdId).isPresent();
    }

    public boolean serves(AppUser member) {
        return member.getFamilyGroup() != null && serves(member.getFamilyGroup().getUuid());
    }

    /** @throws ResponseStatusException 409, with words for the member, if no agent serves their household */
    public void requireAgentFor(AppUser member) {
        if (!serves(member)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Your agent isn’t connected. You can connect it in Household.");
        }
    }

    AgentConnection connectionOf(UUID householdId) {
        return agents.findConnected(householdId)
                .map(HouseholdAgent::connection)
                .orElseThrow(() -> new AgentUnavailableException("No agent is connected for household " + householdId + "."));
    }
}
