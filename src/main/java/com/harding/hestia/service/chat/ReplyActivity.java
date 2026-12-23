package com.harding.hestia.service.chat;

import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.user.FamilyGroup;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * What Hestia does right now for a reply that a member waits for. {@link ReplySteps} holds what it did.
 * <p>
 * A tool call names the household, not the chat, so every reply that the household waits for shows it.
 * The running calls are in memory: right while the server runs as one replica.
 */
@Service
public class ReplyActivity {

    static final String READING = "Reading your message";
    static final String THINKING = "Thinking";

    private final Map<UUID, List<ToolCall>> runningCalls = new ConcurrentHashMap<>();

    /** A tool call that the household sees until it is closed. */
    public final class ToolCall implements AutoCloseable {

        private final UUID householdId;
        private final String label;

        private ToolCall(UUID householdId, String label) {
            this.householdId = householdId;
            this.label = label;
        }

        @Override
        public void close() {
            runningCalls.computeIfPresent(householdId, (id, calls) -> {
                calls.remove(this);
                return calls.isEmpty() ? null : calls;
            });
        }
    }

    public ToolCall show(UUID householdId, String label) {
        ToolCall call = new ToolCall(householdId, label);
        runningCalls.compute(householdId, (id, calls) -> {
            List<ToolCall> running = calls == null ? new CopyOnWriteArrayList<>() : calls;
            running.add(call);
            return running;
        });
        return call;
    }

    /** The newest running tool call, or else what the agent does between calls. Null when no reply is pending. */
    public String of(ChatConversation conversation, boolean hasSteps) {
        if (!conversation.isAwaitingReply()) {
            return null;
        }
        FamilyGroup household = conversation.getOwner().getFamilyGroup();
        List<ToolCall> running = household == null ? List.of() : runningCalls.getOrDefault(household.getUuid(), List.of());
        return running.stream()
                .reduce((older, newer) -> newer)
                .map(call -> call.label)
                .orElse(hasSteps ? THINKING : READING);
    }
}
