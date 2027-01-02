package com.harding.hestia.repository;

import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.area.WebJob;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.ListCrudRepository;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WebJobRepository extends ListCrudRepository<WebJob, UUID> {

    List<WebJob> findAllByHouseholdOrderByAskedAt(FamilyGroup household);

    List<WebJob> findAllByHouseholdAndAskedAtAfterOrderByAskedAtDesc(FamilyGroup household, Instant after);

    List<WebJob> findAllByTodo(Todo todo);

    List<WebJob> findAllByChatAndStatusIn(ChatConversation chat, Collection<WebJob.Status> statuses);

    List<WebJob> findAllByCheckingSinceBefore(Instant before);

    Optional<WebJob> findByIdAndHousehold(UUID id, FamilyGroup household);

    /**
     * For a change. The runner, the member and the agent write to one job at the same time, and without the lock a slow
     * write puts back what a faster one changed: on 2027-01-02 a step brought an old turn back, and the member never
     * saw the next one.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select job from WebJob job where job.id = :id and job.household = :household")
    Optional<WebJob> findForChange(UUID id, FamilyGroup household);
}
