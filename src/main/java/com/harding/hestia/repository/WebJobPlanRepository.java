package com.harding.hestia.repository;

import com.harding.hestia.entity.agent.UnattendedRun.Status;
import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.area.WebJobPlan;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.data.repository.ListCrudRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface WebJobPlanRepository extends ListCrudRepository<WebJobPlan, UUID> {

    Optional<WebJobPlan> findFirstByTodoAndMemberOrderByStartedAtDesc(Todo todo, AppUser member);

    boolean existsByTodo_Household_UuidAndStatusAndStartedAtAfter(UUID householdId, Status status, Instant after);
}
