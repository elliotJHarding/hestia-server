package com.harding.hestia.repository;

import com.harding.hestia.entity.agent.AgentToken;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface AgentTokenRepository extends ListCrudRepository<AgentToken, UUID> {

    Optional<AgentToken> findByTokenHash(String tokenHash);

    List<AgentToken> findAllByHouseholdOrderByCreatedAt(FamilyGroup household);
}
