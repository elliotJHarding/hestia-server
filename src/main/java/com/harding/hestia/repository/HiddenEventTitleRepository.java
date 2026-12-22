package com.harding.hestia.repository;

import com.harding.hestia.entity.calendar.HiddenEventTitle;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.UUID;

public interface HiddenEventTitleRepository extends ListCrudRepository<HiddenEventTitle, UUID> {

    List<HiddenEventTitle> findAllByMember(AppUser member);

    boolean existsByMemberAndTitle(AppUser member, String title);

    void deleteAllByMemberAndTitle(AppUser member, String title);
}
