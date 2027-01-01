package com.harding.hestia.repository;

import com.harding.hestia.entity.area.TripPicture;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.ListCrudRepository;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface TripPictureRepository extends ListCrudRepository<TripPicture, UUID> {

    /** When each of the household's pictures was made, with no picture bytes. */
    @Query("select p.tripId as tripId, p.madeAt as madeAt from TripPicture p where p.trip.household = :household")
    List<PictureStamp> findStampsByHousehold(@Param("household") FamilyGroup household);

    interface PictureStamp {
        UUID getTripId();

        Instant getMadeAt();
    }
}
