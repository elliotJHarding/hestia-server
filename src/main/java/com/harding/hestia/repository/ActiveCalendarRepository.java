package com.harding.hestia.repository;

import com.harding.hestia.entity.user.ActiveCalendar;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.UUID;

public interface ActiveCalendarRepository extends ListCrudRepository<ActiveCalendar, Long> {

    List<ActiveCalendar> findByUser(AppUser user);

    void deleteAllByCalendarIdAndUser_FamilyGroup_Uuid(String calendarId, UUID householdId);

}
