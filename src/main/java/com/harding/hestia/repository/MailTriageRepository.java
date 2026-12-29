package com.harding.hestia.repository;

import com.harding.hestia.entity.mail.MailTriage;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MailTriageRepository extends ListCrudRepository<MailTriage, UUID> {

    List<MailTriage> findAllByStatus(MailTriage.Status status);

    boolean existsByMember_FamilyGroup_UuidAndStatus(UUID householdId, MailTriage.Status status);

    Optional<MailTriage> findFirstByMemberOrderByLastStartedAtDesc(AppUser member);

    List<MailTriage> findTop50ByMemberOrderByStartedAtDesc(AppUser member);

    List<MailTriage> findAllByNotificationDueTrue();

    List<MailTriage> findAllByMemberAndNotificationDueTrue(AppUser member);

    void deleteAllByMember(AppUser member);
}
