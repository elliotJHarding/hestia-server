package com.harding.hestia.repository;

import com.harding.hestia.entity.mail.MailWatch;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MailWatchRepository extends ListCrudRepository<MailWatch, UUID> {

    Optional<MailWatch> findByMember(AppUser member);

    List<MailWatch> findAllByEnabledTrue();

    /** The watches that lost access to the inbox, whose member does not know it yet. */
    List<MailWatch> findAllByEnabledTrueAndAccessLostAtNotNullAndAccessLostToldAtNull();
}
