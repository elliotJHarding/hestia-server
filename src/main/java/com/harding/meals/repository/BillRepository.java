package com.harding.meals.repository;

import com.harding.meals.entity.area.Bill;
import com.harding.meals.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BillRepository extends ListCrudRepository<Bill, UUID> {

    List<Bill> findAllByHousehold(FamilyGroup household);

    Optional<Bill> findByIdAndHousehold(UUID id, FamilyGroup household);
}
