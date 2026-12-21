package com.harding.hestia.repository;

import com.harding.hestia.entity.discovery.DiscoveryStep;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DiscoveryStepRepository extends JpaRepository<DiscoveryStep, UUID> {

    Optional<DiscoveryStep> findFirstByMemberOrderByQueuedAtDesc(AppUser member);

    List<DiscoveryStep> findAllByMemberAndRunIdOrderByPosition(AppUser member, UUID runId);

    /** The members whose run has a step that has not started. */
    @Query("select distinct s.member from DiscoveryStep s where s.conversation is null")
    List<AppUser> findMembersWithWaitingSteps();
}
