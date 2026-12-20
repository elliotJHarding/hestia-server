package com.harding.meals.repository;

import com.harding.meals.entity.area.House;
import com.harding.meals.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.Optional;
import java.util.UUID;

public interface HouseRepository extends ListCrudRepository<House, UUID> {

    Optional<House> findByHousehold(FamilyGroup household);
}
