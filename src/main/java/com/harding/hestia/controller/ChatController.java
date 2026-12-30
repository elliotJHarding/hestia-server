package com.harding.hestia.controller;

import com.harding.hestia.dto.chat.ChatDtos.Conversation;
import com.harding.hestia.dto.chat.ChatDtos.ConversationSummary;
import com.harding.hestia.dto.chat.ChatDtos.SendMessageRequest;
import com.harding.hestia.dto.chat.ChatDtos.StartConversationRequest;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.service.chat.ChatPictures;
import com.harding.hestia.service.chat.ChatService;
import com.harding.hestia.service.chat.Photo;
import com.harding.hestia.service.chat.ReplyActivity;
import com.harding.hestia.service.chat.ReplySteps;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.time.Duration;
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
    private static final int MAX_PICTURES = 4;

    private final ChatService chatService;
    private final ReplySteps replySteps;
    private final ReplyActivity replyActivity;
    private final ChatPictures pictures;

    public ChatController(ChatService chatService, ReplySteps replySteps, ReplyActivity replyActivity,
                          ChatPictures pictures) {
        this.chatService = chatService;
        this.replySteps = replySteps;
        this.replyActivity = replyActivity;
        this.pictures = pictures;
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

    @PostMapping(value = "/{id}/messages", consumes = MediaType.APPLICATION_JSON_VALUE)
    Conversation send(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody SendMessageRequest request) {
        String text = textOf(request.text());
        if (text.isEmpty()) {
            throw badRequest("A message needs some words");
        }
        return view(chatService.send(member, id, text, List.of()));
    }

    /** A message with pictures. The words can be left out. */
    @PostMapping(value = "/{id}/messages", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    Conversation sendWithPictures(@AuthenticationPrincipal AppUser member, @PathVariable UUID id,
                                  @RequestParam(required = false) String text, @RequestParam("picture") List<MultipartFile> uploads) {
        if (uploads.size() > MAX_PICTURES) {
            throw badRequest("A message holds at most " + MAX_PICTURES + " pictures");
        }
        return view(chatService.send(member, id, textOf(text), uploads.stream().map(ChatController::photoOf).toList()));
    }

    /** A picture never changes, so the app can keep it. */
    @GetMapping(value = "/{id}/pictures/{pictureId}", produces = MediaType.IMAGE_JPEG_VALUE)
    ResponseEntity<byte[]> picture(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @PathVariable UUID pictureId) {
        return pictures.jpegOf(member, id, pictureId)
                .map(jpeg -> ResponseEntity.ok()
                        .cacheControl(CacheControl.maxAge(Duration.ofDays(365)).cachePrivate().immutable())
                        .body(jpeg))
                .orElseGet(() -> ResponseEntity.notFound().build());
    }

    private static String textOf(String given) {
        String text = given == null ? "" : given.strip();
        if (text.length() > MAX_MESSAGE_LENGTH) {
            throw badRequest("A message has at most " + MAX_MESSAGE_LENGTH + " characters");
        }
        return text;
    }

    private static Photo photoOf(MultipartFile upload) {
        try {
            return Photo.of(upload.getBytes());
        } catch (IllegalArgumentException e) {
            throw badRequest(e.getMessage());
        } catch (IOException e) {
            throw new UncheckedIOException("Could not read the upload", e);
        }
    }

    private static ResponseStatusException badRequest(String why) {
        return new ResponseStatusException(HttpStatus.BAD_REQUEST, why);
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
        return Conversation.of(conversation, steps, pictures.of(conversation), replyActivity.of(conversation, pendingHasSteps));
    }
}
