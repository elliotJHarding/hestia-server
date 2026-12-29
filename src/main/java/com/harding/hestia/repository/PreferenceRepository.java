package com.harding.hestia.repository;

import com.harding.hestia.entity.preference.Preference;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface PreferenceRepository extends ListCrudRepository<Preference, UUID> {

    List<Preference> findAllByHouseholdOrderByCreatedAt(FamilyGroup household);

    Optional<Preference> findByIdAndHousehold(UUID id, FamilyGroup household);

    boolean existsByHouseholdAndStatusAndCreatedAtAfter(FamilyGroup household, Preference.Status status, Instant after);
}
