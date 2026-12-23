package com.harding.hestia.controller;

import com.harding.hestia.dto.chat.ChatDtos.Conversation;
import com.harding.hestia.dto.chat.ChatDtos.ConversationSummary;
import com.harding.hestia.dto.chat.ChatDtos.SendMessageRequest;
import com.harding.hestia.dto.chat.ChatDtos.StartConversationRequest;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.service.chat.ChatService;
import com.harding.hestia.service.chat.ReplyActivity;
import com.harding.hestia.service.chat.ReplySteps;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A member's chats with the household agent. Replies arrive asynchronously:
 * poll a conversation until {@code awaitingReply} is false.
 */
@RestController
@RequestMapping("/chat/conversations")
public class ChatController {

    private static final int MAX_MESSAGE_LENGTH = 8_000;

    private final ChatService chatService;
    private final ReplySteps replySteps;
    private final ReplyActivity replyActivity;

    public ChatController(ChatService chatService, ReplySteps replySteps, ReplyActivity replyActivity) {
        this.chatService = chatService;
        this.replySteps = replySteps;
        this.replyActivity = replyActivity;
    }

    @GetMapping
    List<ConversationSummary> list(@AuthenticationPrincipal AppUser member) {
        return chatService.conversationsOf(member).stream().map(ConversationSummary::of).toList();
    }

    @PostMapping
    Conversation start(@AuthenticationPrincipal AppUser member, @RequestBody(required = false) StartConversationRequest request) {
        if (request != null && request.todoId() != null) {
            return view(chatService.conversationAboutTodo(member, request.todoId()));
        }
        String area = request != null ? request.area() : null;
        return view(chatService.startConversation(member, area));
    }

    @GetMapping("/{id}")
    Conversation get(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        return view(chatService.conversationOf(member, id));
    }

    @PostMapping("/{id}/messages")
    Conversation send(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody SendMessageRequest request) {
        String text = request.text() == null ? "" : request.text().strip();
        if (text.isEmpty() || text.length() > MAX_MESSAGE_LENGTH) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "A message needs 1 to " + MAX_MESSAGE_LENGTH + " characters");
        }
        return view(chatService.send(member, id, text));
    }

    /** A screen shows the chat's replies to the member, so their phone needs no notification. */
    @PostMapping("/{id}/seen")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void seen(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        chatService.markSeen(member, id);
    }

    private Conversation view(ChatConversation conversation) {
        Map<Long, List<String>> steps = replySteps.of(conversation);
        boolean pendingHasSteps = conversation.getMessages().stream()
                .anyMatch(message -> message.isPending() && steps.containsKey(message.getId()));
        return Conversation.of(conversation, steps, replyActivity.of(conversation, pendingHasSteps));
    }
}
