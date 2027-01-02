package com.harding.hestia.repository;

import com.harding.hestia.entity.area.HouseholdFact;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HouseholdFactRepository extends ListCrudRepository<HouseholdFact, UUID> {

    List<HouseholdFact> findAllByHouseholdOrderByAboutAscNameAsc(FamilyGroup household);

    Optional<HouseholdFact> findByIdAndHousehold(UUID id, FamilyGroup household);
}
