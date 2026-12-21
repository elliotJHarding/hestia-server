package com.harding.hestia.repository;

import com.harding.hestia.entity.area.Bill;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BillRepository extends ListCrudRepository<Bill, UUID> {

    List<Bill> findAllByHousehold(FamilyGroup household);

    Optional<Bill> findByIdAndHousehold(UUID id, FamilyGroup household);
}
