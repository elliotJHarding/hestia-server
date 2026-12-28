package com.harding.hestia.repository;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.HouseholdInvite;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.ListCrudRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HouseholdInviteRepository extends ListCrudRepository<HouseholdInvite, UUID> {

    Optional<HouseholdInvite> findByCodeHash(String codeHash);

    /** Locked until the transaction ends, so that two people cannot accept one invite at the same time. */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select invite from HouseholdInvite invite where invite.codeHash = :codeHash")
    Optional<HouseholdInvite> lockByCodeHash(String codeHash);

    /** The invites that the member accepted, with welcome steps still to do. */
    List<HouseholdInvite> findAllByAcceptedByAndWelcomedAtIsNull(AppUser member);
}
