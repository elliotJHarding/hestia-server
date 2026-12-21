package com.harding.hestia.repository;

import com.harding.hestia.entity.calendar.CalendarNote;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CalendarNoteRepository extends ListCrudRepository<CalendarNote, UUID> {

    List<CalendarNote> findAllByHousehold_Uuid(UUID householdId);

    Optional<CalendarNote> findByHousehold_UuidAndCalendarId(UUID householdId, String calendarId);
}
