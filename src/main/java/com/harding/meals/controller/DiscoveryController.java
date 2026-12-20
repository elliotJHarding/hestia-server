package com.harding.meals.controller;

import com.harding.meals.dto.chat.ChatDtos.Conversation;
import com.harding.meals.entity.chat.ChatConversation;
import com.harding.meals.entity.user.AppUser;
import com.harding.meals.service.chat.ReplySteps;
import com.harding.meals.service.discovery.DiscoveryService;
import com.harding.meals.service.discovery.DiscoveryService.DiscoveryStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * A member asks Hestia to fill the areas from their inbox. The answer is the chat in which the agent's
 * summary arrives: poll it as any other chat.
 */
@RestController
public class DiscoveryController {

    private final DiscoveryService discoveryService;
    private final ReplySteps replySteps;

    public DiscoveryController(DiscoveryService discoveryService, ReplySteps replySteps) {
        this.discoveryService = discoveryService;
        this.replySteps = replySteps;
    }

    @GetMapping("/discovery")
    DiscoveryStatus status(@AuthenticationPrincipal AppUser member) {
        return discoveryService.statusOf(member);
    }

    @PostMapping("/discovery")
    Conversation start(@AuthenticationPrincipal AppUser member) {
        ChatConversation conversation = discoveryService.start(member);
        return Conversation.of(conversation, replySteps.of(conversation));
    }
}
