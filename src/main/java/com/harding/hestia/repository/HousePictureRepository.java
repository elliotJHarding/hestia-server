package com.harding.hestia.repository;

import com.harding.hestia.entity.area.HousePicture;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.ListCrudRepository;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

public interface HousePictureRepository extends ListCrudRepository<HousePicture, UUID> {

    Optional<HousePicture> findByHouseHousehold(FamilyGroup household);

    /** When the house's picture was made, and from what, with no picture bytes. */
    @Query("select p.madeAt as madeAt, p.source as source from HousePicture p where p.houseId = ?1")
    Optional<PictureStamp> findStampByHouseId(UUID houseId);

    interface PictureStamp {
        Instant getMadeAt();

        String getSource();
    }
}
