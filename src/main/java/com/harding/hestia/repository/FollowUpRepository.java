package com.harding.hestia.repository;

import com.harding.hestia.entity.review.FollowUp;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface FollowUpRepository extends ListCrudRepository<FollowUp, UUID> {

    List<FollowUp> findAllByHouseholdOrderByLookOn(FamilyGroup household);

    Optional<FollowUp> findByIdAndHousehold(UUID id, FamilyGroup household);
}
