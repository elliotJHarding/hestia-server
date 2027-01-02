package com.harding.hestia.repository;

import com.harding.hestia.entity.agent.UnattendedRun.Status;
import com.harding.hestia.entity.area.WebJobCheck;
import org.springframework.data.repository.ListCrudRepository;

import java.time.Instant;
import java.util.UUID;

public interface WebJobCheckRepository extends ListCrudRepository<WebJobCheck, UUID> {

    boolean existsByJob_Household_UuidAndStatusAndStartedAtAfter(UUID householdId, Status status, Instant after);
}
