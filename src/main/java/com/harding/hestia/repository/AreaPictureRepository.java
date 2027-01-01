package com.harding.hestia.repository;

import com.harding.hestia.entity.area.AreaPicture;
import com.harding.hestia.entity.area.CustomArea;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.Optional;
import java.util.UUID;

public interface AreaPictureRepository extends ListCrudRepository<AreaPicture, UUID> {

    Optional<AreaPicture> findByIdAndArea_Household(UUID id, FamilyGroup household);

    boolean existsByIdAndArea(UUID id, CustomArea area);
}
