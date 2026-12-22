package com.harding.hestia.service.push;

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
 * Only the answer to a member's own chat can hold words from an email. A notification that nobody asked for never does.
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

    /** One notification for each chat: a newer reply takes the place of the older one. */
    public void chatReply(AppUser member, UUID chatId, String title, String body) {
        String tag = "chat-" + chatId;
        // The app shows the notification itself while it is open, and reads the tag from the data.
        sendSafely(member, new PushMessage(title, body, Map.of("conversationId", chatId.toString(), "tag", tag), tag));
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

    /** A push fault never fails the work that the notification is about: it is logged only. */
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
