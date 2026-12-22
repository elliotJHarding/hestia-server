package com.harding.hestia.service.chat;

import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatMessage;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.ChatMessageRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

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
}
