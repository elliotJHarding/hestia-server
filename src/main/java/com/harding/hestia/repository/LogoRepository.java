package com.harding.hestia.repository;

import com.harding.hestia.entity.area.Logo;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface LogoRepository extends ListCrudRepository<Logo, UUID> {

    List<Logo> findAllByHouseholdOrderByName(FamilyGroup household);

    Optional<Logo> findByIdAndHousehold(UUID id, FamilyGroup household);
}
