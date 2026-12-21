package com.harding.hestia.repository;

import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MailConnectionRepository extends ListCrudRepository<MailConnection, UUID> {

    Optional<MailConnection> findByMember(AppUser member);

    List<MailConnection> findAllByMember_FamilyGroup(FamilyGroup household);
}
