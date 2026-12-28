package com.harding.hestia.util;

import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.HouseholdAgentRepository;
import com.harding.hestia.service.agent.HouseholdAgents;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Every household in a test has an agent, except those that the test takes it from, and those that connect their own.
 */
public class TestAgents extends HouseholdAgents {

    @TestConfiguration
    public static class Config {
        @Bean
        @Primary
        TestAgents testAgents(HouseholdAgentRepository agents) {
            return new TestAgents(agents);
        }
    }

    private final Set<UUID> withoutAgent = ConcurrentHashMap.newKeySet();
    private final Set<UUID> connectTheirOwn = ConcurrentHashMap.newKeySet();

    private TestAgents(HouseholdAgentRepository agents) {
        super(agents);
    }

    public void takeFrom(FamilyGroup household) {
        withoutAgent.add(household.getUuid());
    }

    /** From now on, only a connection that passed its checks counts. */
    public void mustConnect(FamilyGroup household) {
        connectTheirOwn.add(household.getUuid());
    }

    @Override
    public boolean serves(UUID householdId) {
        return connectTheirOwn.contains(householdId) ? super.serves(householdId) : !withoutAgent.contains(householdId);
    }
}
