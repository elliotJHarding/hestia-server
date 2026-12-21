package com.harding.hestia.repository;

import com.harding.hestia.entity.calendar.CalendarProposal;
import org.springframework.data.repository.ListCrudRepository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CalendarProposalRepository extends ListCrudRepository<CalendarProposal, UUID> {

    List<CalendarProposal> findAllByHousehold_UuidAndStatusAndCurrentEndGreaterThanEqualOrderByCurrentStart(
            UUID householdId, CalendarProposal.Status status, LocalDateTime endsFrom);

    List<CalendarProposal> findAllByHousehold_UuidAndStatusAndCalendarIdAndEventId(
            UUID householdId, CalendarProposal.Status status, String calendarId, String eventId);

    Optional<CalendarProposal> findByIdAndHousehold_Uuid(UUID id, UUID householdId);
}
