package com.harding.hestia.dto.chat;

import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatMessage;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Chat API shapes. Kept here, not in meals_model, for the chat MVP.
 * Move them into the contract when the chat API settles.
 */
public final class ChatDtos {

    private ChatDtos() {
    }

    /** todoId starts the chat about a todo, or gives back the member's chat about it. */
    public record StartConversationRequest(String area, UUID todoId) {
    }

    public record SendMessageRequest(String text) {
    }

    public record ConversationSummary(UUID id, String title, String area, UUID todoId, Instant updatedAt, boolean awaitingReply) {

        public static ConversationSummary of(ChatConversation conversation) {
            return new ConversationSummary(
                    conversation.getId(),
                    conversation.getTitle(),
                    conversation.getArea(),
                    conversation.getTodoId(),
                    conversation.getUpdatedAt(),
                    conversation.isAwaitingReply());
        }
    }

    public record Conversation(UUID id, String title, String area, UUID todoId, boolean awaitingReply, List<Message> messages) {

        /**
         * @param steps    the step texts of each agent reply, by reply id
         * @param pictures the picture ids of each member message, by message id
         * @param activity what Hestia does now for the pending reply
         */
        public static Conversation of(ChatConversation conversation, Map<Long, List<String>> steps,
                                      Map<Long, List<UUID>> pictures, String activity) {
            return new Conversation(
                    conversation.getId(),
                    conversation.getTitle(),
                    conversation.getArea(),
                    conversation.getTodoId(),
                    conversation.isAwaitingReply(),
                    conversation.getMessages().stream()
                            .map(message -> Message.of(message, steps.getOrDefault(message.getId(), List.of()),
                                    pictures.getOrDefault(message.getId(), List.of()),
                                    message.isPending() ? activity : null))
                            .toList());
        }
    }

    /**
     * @param steps    what the agent did for this reply, oldest first. Empty for a member's message.
     * @param pictures the ids of the pictures that the member sent. The app gets each one from /pictures/{id}.
     * @param fromWeb  Hestia's browser found this. The steps are what the browser did.
     * @param activity what Hestia does now, for example "Reading an email". Null unless the reply is pending.
     */
    public record Message(Long id, ChatMessage.Author author, ChatMessage.Status status, String text, Instant createdAt,
                          List<String> steps, List<UUID> pictures, boolean fromWeb, String activity) {

        public static Message of(ChatMessage message, List<String> steps, List<UUID> pictures, String activity) {
            return new Message(message.getId(), message.getAuthor(), message.getStatus(), message.getText(),
                    message.getCreatedAt(), steps, pictures, message.isFromWeb(), activity);
        }
    }
}
