package com.harding.hestia.service.live;

import org.springframework.stereotype.Component;
import org.springframework.web.socket.*;
import org.springframework.web.socket.handler.AbstractWebSocketHandler;
import org.springframework.web.socket.handler.ConcurrentWebSocketSessionDecorator;

import java.io.IOException;
import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Joins the runner and the member of one web job, while the member uses the runner's page. The runner and the phone
 * encrypt what they send for each other. Hestia passes it on, keeps nothing, and cannot read it.
 * In memory: right while the server runs as one replica.
 */
@Component
public class LiveRelay extends AbstractWebSocketHandler {

    public enum Side {
        RUNNER, MEMBER;

        Side other() {
            return this == RUNNER ? MEMBER : RUNNER;
        }
    }

    static final String JOB = "job";
    static final String SIDE = "side";

    /** One picture of a page. */
    private static final int LARGEST_MESSAGE = 2 * 1024 * 1024;
    private static final int LARGEST_HELLO = 8 * 1024;
    private static final int SEND_LIMIT_MS = 10_000;
    private static final int LARGEST_QUEUE = 3 * LARGEST_MESSAGE;

    private final Map<UUID, Map<Side, WebSocketSession>> rooms = new ConcurrentHashMap<>();

    @Override
    public void afterConnectionEstablished(WebSocketSession session) {
        session.setBinaryMessageSizeLimit(LARGEST_MESSAGE);
        session.setTextMessageSizeLimit(LARGEST_HELLO);
        WebSocketSession safe = new ConcurrentWebSocketSessionDecorator(session, SEND_LIMIT_MS, LARGEST_QUEUE);
        rooms.compute(jobOf(session), (job, room) -> {
            Map<Side, WebSocketSession> joined = room == null ? new EnumMap<>(Side.class) : new EnumMap<>(room);
            // A member who comes back takes the place of the old connection.
            close(joined.put(sideOf(session), safe));
            return joined;
        });
    }

    @Override
    protected void handleTextMessage(WebSocketSession session, TextMessage message) throws IOException {
        passOn(session, message);
    }

    @Override
    protected void handleBinaryMessage(WebSocketSession session, BinaryMessage message) throws IOException {
        passOn(session, message);
    }

    @Override
    public void afterConnectionClosed(WebSocketSession session, CloseStatus status) {
        rooms.computeIfPresent(jobOf(session), (job, room) -> {
            WebSocketSession current = room.get(sideOf(session));
            if (current == null || !current.getId().equals(session.getId())) {
                return room;
            }
            Map<Side, WebSocketSession> left = new EnumMap<>(room);
            left.remove(sideOf(session));
            if (sideOf(session) == Side.RUNNER) {
                close(left.remove(Side.MEMBER));
            }
            return left.isEmpty() ? null : left;
        });
    }

    private void passOn(WebSocketSession from, WebSocketMessage<?> message) throws IOException {
        WebSocketSession to = rooms.getOrDefault(jobOf(from), Map.of()).get(sideOf(from).other());
        if (to != null && to.isOpen()) {
            to.sendMessage(message);
        }
    }

    private static UUID jobOf(WebSocketSession session) {
        return (UUID) session.getAttributes().get(JOB);
    }

    private static Side sideOf(WebSocketSession session) {
        return (Side) session.getAttributes().get(SIDE);
    }

    private static void close(WebSocketSession session) {
        if (session == null) {
            return;
        }
        try {
            session.close();
        } catch (IOException e) {
            // The other side is gone already.
        }
    }
}
