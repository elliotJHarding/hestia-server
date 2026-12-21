package com.harding.hestia.repository;

import com.harding.hestia.entity.area.Vehicle;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VehicleRepository extends ListCrudRepository<Vehicle, UUID> {

    List<Vehicle> findAllByHouseholdOrderByName(FamilyGroup household);

    Optional<Vehicle> findByIdAndHousehold(UUID id, FamilyGroup household);
}
