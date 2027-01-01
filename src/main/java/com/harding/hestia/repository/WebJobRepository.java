package com.harding.hestia.repository;

import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.area.WebJob;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.data.repository.ListCrudRepository;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface WebJobRepository extends ListCrudRepository<WebJob, UUID> {

    List<WebJob> findAllByHouseholdOrderByAskedAt(FamilyGroup household);

    List<WebJob> findAllByHouseholdAndAskedAtAfterOrderByAskedAtDesc(FamilyGroup household, Instant after);

    List<WebJob> findAllByTodo(Todo todo);

    List<WebJob> findAllByChatAndStatus(ChatConversation chat, WebJob.Status status);

    Optional<WebJob> findByIdAndHousehold(UUID id, FamilyGroup household);
}
