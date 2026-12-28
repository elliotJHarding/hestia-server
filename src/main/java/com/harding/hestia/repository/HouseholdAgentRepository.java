package com.harding.hestia.repository;

import com.harding.hestia.entity.agent.HouseholdAgent;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.ListCrudRepository;

import java.util.Optional;
import java.util.UUID;

public interface HouseholdAgentRepository extends ListCrudRepository<HouseholdAgent, UUID> {

    @Query("select agent from HouseholdAgent agent where agent.household.uuid = :householdId")
    Optional<HouseholdAgent> findByHousehold(UUID householdId);

    /** Only an agent that passed every check. */
    @Query("select agent from HouseholdAgent agent where agent.household.uuid = :householdId and agent.connectedAt is not null")
    Optional<HouseholdAgent> findConnected(UUID householdId);

    /** Locked until the transaction ends, so that a code gives its keys only once. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select agent from HouseholdAgent agent where agent.pairingCodeHash = :codeHash")
    Optional<HouseholdAgent> lockByPairingCodeHash(String codeHash);

    /** Locked, so that a member's change and a test result cannot overwrite each other. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select agent from HouseholdAgent agent where agent.household.uuid = :householdId")
    Optional<HouseholdAgent> lockByHousehold(UUID householdId);

    /** Empty when a newer run started, or when the agent was disconnected. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select agent from HouseholdAgent agent where agent.checkRun = :checkRun")
    Optional<HouseholdAgent> lockByCheckRun(UUID checkRun);
}
