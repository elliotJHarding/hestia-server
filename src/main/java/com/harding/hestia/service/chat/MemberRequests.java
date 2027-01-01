package com.harding.hestia.service.chat;

import com.harding.hestia.service.area.Actor;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatMessage;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.ChatMessageRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Whether a member asks the agent for something now. A tool call names the household, not the chat, so the sign is
 * a member who waits for a reply in a chat that they started. A task that the server started does not count: there
 * the agent works from emails, and nobody asked for a change.
 */
@Component
public class MemberRequests {

    private final ChatMessageRepository messages;

    public MemberRequests(ChatMessageRepository messages) {
        this.messages = messages;
    }

    /** The member who asks. When two ask at once, the one who asked last. */
    @Transactional(readOnly = true)
    public Optional<AppUser> askingMember(UUID householdId) {
        return messages.findPendingRepliesOfHousehold(householdId).stream()
                .filter(reply -> reply.getConversation().getTask() == null)
                .max((first, second) -> first.getId().compareTo(second.getId()))
                .map(ChatMessage::getConversation)
                .map(ChatConversation::getOwner);
    }

    @Transactional(readOnly = true)
    public boolean isAsking(UUID householdId, String name) {
        return messages.findPendingRepliesOfHousehold(householdId).stream()
                .map(ChatMessage::getConversation)
                .filter(chat -> chat.getTask() == null)
                .anyMatch(chat -> Actor.member(chat.getOwner()).name().equalsIgnoreCase(name.strip()));
    }

    /**
     * Whether a tool call can only come from a member's own words: one chat waits, a member started it, and it holds
     * nothing from an email or a website. With two chats, the call can be from either.
     */
    @Transactional(readOnly = true)
    public boolean isSurelyAMembersOwnWord(UUID householdId) {
        List<ChatConversation> waiting = messages.findPendingRepliesOfHousehold(householdId).stream()
                .map(ChatMessage::getConversation).toList();
        return waiting.size() == 1 && waiting.getFirst().getTask() == null && !waiting.getFirst().canHoldWordsOfOthers();
    }

    /** The agent is about to see mail, for any of the chats that wait. */
    @Transactional
    public void mailIsRead(UUID householdId) {
        messages.findPendingRepliesOfHousehold(householdId).forEach(reply -> reply.getConversation().mailWasRead());
    }
}
