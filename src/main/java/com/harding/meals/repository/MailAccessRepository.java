package com.harding.meals.repository;

import com.harding.meals.entity.mail.MailAccess;
import com.harding.meals.entity.mail.MailAccessKind;
import com.harding.meals.entity.user.AppUser;
import com.harding.meals.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public interface MailAccessRepository extends ListCrudRepository<MailAccess, UUID> {

    long countByHouseholdAndKindAndAccessedAtAfter(FamilyGroup household, MailAccessKind kind, OffsetDateTime after);

    List<MailAccess> findTop200ByInboxOrderByAccessedAtDesc(AppUser inbox);

    List<MailAccess> findAllByInbox(AppUser inbox);
}
