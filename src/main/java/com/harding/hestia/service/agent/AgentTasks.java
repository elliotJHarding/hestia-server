package com.harding.hestia.service.agent;

import com.harding.hestia.properties.AgentProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

/** Gives the agent a task and waits until it finishes. */
@Component
public class AgentTasks {

    private final A2aClient a2aClient;
    private final AgentProperties properties;

    public AgentTasks(A2aClient a2aClient, AgentProperties properties) {
        this.a2aClient = a2aClient;
        this.properties = properties;
    }

    /** Blocks. The task is still working when maxWait ends first. */
    public A2aTask run(String contextId, String messageId, String text, Duration maxWait) {
        A2aTask task = a2aClient.sendMessage(contextId, messageId, text);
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
