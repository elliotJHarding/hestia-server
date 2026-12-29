package com.harding.hestia.repository;

import com.harding.hestia.entity.agent.AgentToken;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgentTokenRepository extends ListCrudRepository<AgentToken, UUID> {

    Optional<AgentToken> findByTokenHash(String tokenHash);

    /** The households that have an agent. */
    @Query("select h from FamilyGroup h where exists (select t from AgentToken t where t.household = h "
            + "and t.tokenClass = com.harding.hestia.entity.agent.AgentTokenClass.MAIN)")
    List<FamilyGroup> findHouseholdsWithAnAgent();

    List<AgentToken> findAllByHouseholdOrderByCreatedAt(FamilyGroup household);
}
