package com.harding.hestia.repository;

import com.harding.hestia.entity.area.CustomArea;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CustomAreaRepository extends ListCrudRepository<CustomArea, UUID> {

    List<CustomArea> findAllByHouseholdOrderByName(FamilyGroup household);

    Optional<CustomArea> findByHouseholdAndKey(FamilyGroup household, String key);

    /** In every household. */
    List<CustomArea> findAllByKey(String key);

    boolean existsByHouseholdAndKey(FamilyGroup household, String key);
}
