package com.harding.hestia.repository;

import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatTask;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ChatConversationRepository extends JpaRepository<ChatConversation, UUID> {

    List<ChatConversation> findAllByOwnerOrderByUpdatedAtDesc(AppUser owner);

    Optional<ChatConversation> findByIdAndOwner(UUID id, AppUser owner);

    Optional<ChatConversation> findFirstByOwnerAndTodoIdOrderByUpdatedAtDesc(AppUser owner, UUID todoId);

    Optional<ChatConversation> findFirstByOwnerAndTaskOrderByUpdatedAtDesc(AppUser owner, ChatTask task);
}
