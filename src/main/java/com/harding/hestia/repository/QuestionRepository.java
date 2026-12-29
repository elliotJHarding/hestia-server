package com.harding.hestia.repository;

import com.harding.hestia.entity.area.Question;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface QuestionRepository extends ListCrudRepository<Question, UUID> {

    List<Question> findAllByHouseholdOrderByAskedAt(FamilyGroup household);

    Optional<Question> findByIdAndHousehold(UUID id, FamilyGroup household);

    /** A null member finds the question for the household. */
    Optional<Question> findFirstByHouseholdAndMemberAndTopic(FamilyGroup household, AppUser member, String topic);

    long countByHouseholdAndAskedAtAfter(FamilyGroup household, Instant after);

    long countByHouseholdAndStatus(FamilyGroup household, Question.Status status);
}
