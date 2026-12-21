package com.harding.hestia.repository;

import com.harding.hestia.entity.area.InsurancePolicy;
import com.harding.hestia.entity.area.Vehicle;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface InsurancePolicyRepository extends ListCrudRepository<InsurancePolicy, UUID> {

    List<InsurancePolicy> findAllByHousehold(FamilyGroup household);

    Optional<InsurancePolicy> findByIdAndHousehold(UUID id, FamilyGroup household);

    List<InsurancePolicy> findAllByVehicle(Vehicle vehicle);
}
