package com.harding.hestia.service.chat;

import com.harding.hestia.entity.chat.ChatMessage;
import com.harding.hestia.properties.AgentProperties;
import com.harding.hestia.repository.ChatMessageRepository;
import com.harding.hestia.service.agent.A2aClient;
import com.harding.hestia.service.agent.A2aTask;
import com.harding.hestia.service.push.PushNotifications;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.List;

/**
 * Gets the agent's reply for one member message, off the request thread, and writes it
 * to the pending reply. The client polls the conversation to see it, and the member's phones get a notification.
 */
@Component
public class AgentReplyWorker {

    private static final Logger log = LoggerFactory.getLogger(AgentReplyWorker.class);

    private final A2aClient a2aClient;
    private final ChatMessageRepository messageRepository;
    private final AgentProperties properties;
    private final TaskExecutor taskExecutor;
    private final PushNotifications notifications;

    public AgentReplyWorker(A2aClient a2aClient,
                            ChatMessageRepository messageRepository,
                            AgentProperties properties,
                            TaskExecutor taskExecutor,
                            PushNotifications notifications) {
        this.a2aClient = a2aClient;
        this.messageRepository = messageRepository;
        this.properties = properties;
        this.taskExecutor = taskExecutor;
        this.notifications = notifications;
    }

    /** maxWait: after this, a reply that has not arrived is shown as failed. */
    public record AgentRequest(Long pendingReplyId, String contextId, String messageId, String text, Duration maxWait) {
    }

    /**
     * A reply that is pending when the server starts has no thread to fetch it: the threads stopped with the
     * old server. Mark it failed, so that the member can ask again and a discovery run does not wait for ever.
     * Right while the server runs as one replica.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void failRepliesThatAServerRestartStopped() {
        List<ChatMessage> orphaned = messageRepository.findAllByStatus(ChatMessage.Status.PENDING);
        orphaned.forEach(reply -> reply.fail("Hestia stopped while replying. Try again."));
        messageRepository.saveAll(orphaned);
        if (!orphaned.isEmpty()) {
            log.warn("Marked {} replies failed that a server restart stopped", orphaned.size());
        }
    }

    public void fetchReplyLater(AgentRequest request) {
        taskExecutor.execute(() -> fetchReply(request));
    }

    void fetchReply(AgentRequest request) {
        ChatMessage reply = messageRepository.findById(request.pendingReplyId()).orElseThrow();
        try {
            A2aTask task = awaitFinished(a2aClient.sendMessage(request.contextId(), request.messageId(), request.text()),
                    request.maxWait());
            if (task.isCompleted()) {
                reply.complete(task.replyText() != null ? task.replyText() : "(Hestia finished without a reply.)");
            } else if (task.isWorking()) {
                reply.fail("Hestia is taking too long to reply. Try again later.");
            } else {
                log.warn("Agent task {} ended in state {}", task.id(), task.state());
                reply.fail("Hestia could not finish this. Try again.");
            }
        } catch (RuntimeException e) {
            log.error("Could not get the agent's reply for message {}", request.messageId(), e);
            reply.fail("Hestia is not reachable at the moment. Try again later.");
        }
        messageRepository.save(reply);
        notifications.replyFinished(reply);
    }

    private A2aTask awaitFinished(A2aTask task, Duration maxWait) {
        Instant deadline = Instant.now().plus(maxWait);
        while (task.isWorking() && Instant.now().isBefore(deadline)) {
            sleep(Duration.ofSeconds(properties.getPollIntervalSeconds()));
            task = a2aClient.getTask(task.id());
        }
        return task;
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while waiting for the agent", e);
        }
    }
}
