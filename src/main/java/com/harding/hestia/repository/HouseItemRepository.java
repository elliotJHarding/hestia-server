package com.harding.hestia.repository;

import com.harding.hestia.entity.area.HouseItem;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HouseItemRepository extends ListCrudRepository<HouseItem, UUID> {

    List<HouseItem> findAllByHousehold(FamilyGroup household);

    Optional<HouseItem> findByIdAndHousehold(UUID id, FamilyGroup household);
}
