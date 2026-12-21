package com.harding.hestia.repository;

import com.harding.hestia.entity.calendar.HestiaEvent;
import org.springframework.data.repository.ListCrudRepository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HestiaEventRepository extends ListCrudRepository<HestiaEvent, UUID> {

    List<HestiaEvent> findAllByHousehold_Uuid(UUID householdId);

    Optional<HestiaEvent> findByHousehold_UuidAndCalendarIdAndEventId(UUID householdId, String calendarId, String eventId);

    Optional<HestiaEvent> findFirstByHousehold_UuidAndSourceEmailIdAndAddedForDay(UUID householdId, String sourceEmailId,
                                                                                LocalDate day);
}
