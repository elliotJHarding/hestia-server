package com.harding.hestia.repository;

import com.harding.hestia.entity.chat.ChatMessage;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.UUID;

public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    @Query("""
            select m from ChatMessage m
            where m.author = com.harding.hestia.entity.chat.ChatMessage.Author.AGENT
              and m.status = com.harding.hestia.entity.chat.ChatMessage.Status.PENDING
              and m.conversation.owner.familyGroup.uuid = :householdId""")
    List<ChatMessage> findPendingRepliesOfHousehold(UUID householdId);

    List<ChatMessage> findAllByStatus(ChatMessage.Status status);
}
