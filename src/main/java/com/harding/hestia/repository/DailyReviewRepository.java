package com.harding.hestia.repository;

import com.harding.hestia.entity.agent.UnattendedRun.Status;
import com.harding.hestia.entity.review.DailyReview;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DailyReviewRepository extends ListCrudRepository<DailyReview, UUID> {

    List<DailyReview> findAllByStatus(Status status);

    Optional<DailyReview> findFirstByHousehold_UuidAndStatus(UUID householdId, Status status);

    Optional<DailyReview> findByHousehold_UuidAndDay(UUID householdId, LocalDate day);

    /** With DONE: the last morning that the agent looked at. */
    Optional<DailyReview> findFirstByHouseholdAndStatusOrderByDayDesc(FamilyGroup household, Status status);

    List<DailyReview> findAllByNotificationDueTrue();

    List<DailyReview> findAllByHousehold(FamilyGroup household);
}
