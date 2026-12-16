package com.harding.meals.repository;

import com.harding.meals.entity.area.Vehicle;
import com.harding.meals.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface VehicleRepository extends ListCrudRepository<Vehicle, UUID> {

    List<Vehicle> findAllByHouseholdOrderByName(FamilyGroup household);

    Optional<Vehicle> findByIdAndHousehold(UUID id, FamilyGroup household);
}
