package com.harding.meals.repository;

import com.harding.meals.entity.area.InsurancePolicy;
import com.harding.meals.entity.area.Vehicle;
import com.harding.meals.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InsurancePolicyRepository extends ListCrudRepository<InsurancePolicy, UUID> {

    List<InsurancePolicy> findAllByHousehold(FamilyGroup household);

    Optional<InsurancePolicy> findByIdAndHousehold(UUID id, FamilyGroup household);

    List<InsurancePolicy> findAllByVehicle(Vehicle vehicle);
}
