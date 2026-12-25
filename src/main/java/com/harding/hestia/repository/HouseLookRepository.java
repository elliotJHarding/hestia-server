package com.harding.hestia.repository;

import com.harding.hestia.dto.area.AreaDtos.HouseLookView;
import com.harding.hestia.entity.area.HouseLook;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.ListCrudRepository;

import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;

public interface HouseLookRepository extends ListCrudRepository<HouseLook, UUID> {

    Optional<HouseLook> findByHouseHousehold(FamilyGroup household);

    /** The look that the house has on the day, with no picture bytes. */
    @Query("""
            select new com.harding.hestia.dto.area.AreaDtos$HouseLookView(l.name, l.lastDay, l.madeAt)
            from HouseLook l where l.houseId = ?1 and (l.lastDay is null or l.lastDay >= ?2)""")
    Optional<HouseLookView> findShownOn(UUID houseId, LocalDate day);
}
