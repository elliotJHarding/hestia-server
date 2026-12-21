package com.harding.hestia.repository;

import com.harding.hestia.entity.area.VehiclePicture;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.ListCrudRepository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface VehiclePictureRepository extends ListCrudRepository<VehiclePicture, UUID> {

    /** When each of the household's pictures was made, with no picture bytes. */
    @Query("select p.vehicleId as vehicleId, p.madeAt as madeAt from VehiclePicture p where p.vehicle.household = :household")
    List<PictureStamp> findStampsByHousehold(@Param("household") FamilyGroup household);

    interface PictureStamp {
        UUID getVehicleId();

        Instant getMadeAt();
    }
}
