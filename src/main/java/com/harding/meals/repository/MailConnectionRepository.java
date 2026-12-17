package com.harding.meals.repository;

import com.harding.meals.entity.mail.MailConnection;
import com.harding.meals.entity.user.AppUser;
import com.harding.meals.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface MailConnectionRepository extends ListCrudRepository<MailConnection, UUID> {

    Optional<MailConnection> findByMember(AppUser member);

    List<MailConnection> findAllByMember_FamilyGroup(FamilyGroup household);
}
