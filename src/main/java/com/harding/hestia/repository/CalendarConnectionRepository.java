package com.harding.hestia.repository;

import com.harding.hestia.entity.calendar.CalendarConnection;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.data.repository.ListCrudRepository;
import org.springframework.transaction.annotation.Transactional;

import java.util.Optional;
import java.util.UUID;

public interface CalendarConnectionRepository extends ListCrudRepository<CalendarConnection, UUID> {

    Optional<CalendarConnection> findByMember(AppUser member);

    @Transactional
    void deleteByMember(AppUser member);
}
