package com.harding.meals.dto.chat;

import com.harding.meals.entity.chat.ChatConversation;
import com.harding.meals.entity.chat.ChatMessage;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Chat API shapes. Kept here, not in meals_model, for the chat MVP.
 * Move them into the contract when the chat API settles.
 */
public final class ChatDtos {

    private ChatDtos() {
    }

    public record StartConversationRequest(String area) {
    }

    public record SendMessageRequest(String text) {
    }

    public record ConversationSummary(UUID id, String title, String area, Instant updatedAt, boolean awaitingReply) {

        public static ConversationSummary of(ChatConversation conversation) {
            return new ConversationSummary(
                    conversation.getId(),
                    conversation.getTitle(),
                    conversation.getArea(),
                    conversation.getUpdatedAt(),
                    conversation.isAwaitingReply());
        }
    }

    public record Conversation(UUID id, String title, String area, boolean awaitingReply, List<Message> messages) {

        public static Conversation of(ChatConversation conversation) {
            return new Conversation(
                    conversation.getId(),
                    conversation.getTitle(),
                    conversation.getArea(),
                    conversation.isAwaitingReply(),
                    conversation.getMessages().stream().map(Message::of).toList());
        }
    }

    public record Message(Long id, ChatMessage.Author author, ChatMessage.Status status, String text, Instant createdAt) {

        public static Message of(ChatMessage message) {
            return new Message(message.getId(), message.getAuthor(), message.getStatus(), message.getText(), message.getCreatedAt());
        }
    }
}
