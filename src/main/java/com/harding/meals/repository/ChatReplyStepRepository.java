package com.harding.meals.repository;

import com.harding.meals.entity.chat.ChatConversation;
import com.harding.meals.entity.chat.ChatReplyStep;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ChatReplyStepRepository extends JpaRepository<ChatReplyStep, Long> {

    List<ChatReplyStep> findAllByReply_ConversationOrderById(ChatConversation conversation);
}
