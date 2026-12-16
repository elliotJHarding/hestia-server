package com.harding.meals.repository;

import com.harding.meals.entity.agent.AgentToken;
import com.harding.meals.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgentTokenRepository extends ListCrudRepository<AgentToken, UUID> {

    Optional<AgentToken> findByTokenHash(String tokenHash);

    List<AgentToken> findAllByHouseholdOrderByCreatedAt(FamilyGroup household);
}
