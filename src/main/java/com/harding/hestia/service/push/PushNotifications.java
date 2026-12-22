package com.harding.hestia.service.push;

import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatMessage;
import com.harding.hestia.entity.push.PushDevice;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.PushDeviceRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Tells a member's phones when something needs them, for example a finished chat reply.
 * A notification never carries the reply itself: the member opens the app to read it.
 */
@Service
public class PushNotifications {

    private static final Logger log = LoggerFactory.getLogger(PushNotifications.class);

    private final PushDeviceRepository devices;
    private final PushSender sender;

    public PushNotifications(PushDeviceRepository devices, PushSender sender) {
        this.devices = devices;
        this.sender = sender;
    }

    @Transactional
    public void register(AppUser member, String token) {
        devices.findByToken(token).ifPresentOrElse(
                device -> device.registerTo(member),
                () -> devices.save(new PushDevice(token, member)));
    }

    /** A push fault never fails the reply: it is logged only. */
    public void replyFinished(ChatMessage reply) {
        try {
            ChatConversation chat = reply.getConversation();
            String body = (reply.isCompletedAgentReply() ? "Hestia replied in “%s”" : "Hestia could not reply in “%s”")
                    .formatted(chat.getTitle());
            send(chat.getOwner(), new PushMessage("Hestia", body, Map.of("conversationId", chat.getId().toString())));
        } catch (RuntimeException e) {
            log.warn("Could not send the reply notification for message {}", reply.getId(), e);
        }
    }

    /** The words of an email can reach a todo, so the notification gives only the number. */
    public void urgentTodos(AppUser member, int count) {
        String body = count == 1 ? "Hestia found something urgent in your email" : "Hestia found %d urgent things in your email".formatted(count);
        sendSafely(member, new PushMessage("Hestia", body, Map.of("screen", "todos")));
    }

    /** Not the todo's title: the words of an email can reach it. */
    public void todoAssigned(AppUser assignee, String by, UUID todoId) {
        sendSafely(assignee, new PushMessage("Hestia", by + " gave you a todo",
                Map.of("screen", "todos", "todoId", todoId.toString())));
    }

    public void mailAccessLost(AppUser member) {
        sendSafely(member, new PushMessage("Hestia", "Hestia can no longer read your inbox. Connect it again.",
                Map.of("screen", "household")));
    }

    private void sendSafely(AppUser member, PushMessage message) {
        try {
            send(member, message);
        } catch (RuntimeException e) {
            log.warn("Could not send a notification to member {}", member.getId(), e);
        }
    }

    private void send(AppUser member, PushMessage message) {
        List<String> tokens = devices.findAllByOwner(member).stream().map(PushDevice::getToken).toList();
        if (tokens.isEmpty()) {
            return;
        }
        Set<String> unknown = sender.send(tokens, message);
        if (!unknown.isEmpty()) {
            devices.deleteAllByTokenIn(unknown);
        }
    }
}
