package com.harding.hestia.repository;

import com.harding.hestia.entity.area.Trip;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface TripRepository extends ListCrudRepository<Trip, UUID> {

    List<Trip> findAllByHousehold(FamilyGroup household);

    Optional<Trip> findByIdAndHousehold(UUID id, FamilyGroup household);
}
