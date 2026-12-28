package com.harding.hestia.service.agent;

import com.harding.hestia.properties.AgentProperties;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Function;

/** Gives a household's agent a task and waits until it finishes. */
@Component
public class AgentTasks {

    private final A2aClient a2aClient;
    private final AgentProperties properties;

    public AgentTasks(A2aClient a2aClient, AgentProperties properties) {
        this.a2aClient = a2aClient;
        this.properties = properties;
    }

    /** Blocks. The task is still working when maxWait ends first. */
    public A2aTask run(UUID householdId, String contextId, String messageId, String text, Duration maxWait) {
        return untilFinished(a2aClient.sendMessage(householdId, contextId, messageId, text), maxWait,
                taskId -> a2aClient.getTask(householdId, taskId));
    }

    /** For a connection that no household uses yet, because its checks still run. */
    A2aTask runOn(AgentConnection agent, String contextId, String text, Duration maxWait) {
        return untilFinished(a2aClient.sendMessageTo(agent, contextId, UUID.randomUUID().toString(), text), maxWait,
                taskId -> a2aClient.getTaskFrom(agent, taskId));
    }

    private A2aTask untilFinished(A2aTask task, Duration maxWait, Function<String, A2aTask> latest) {
        Instant deadline = Instant.now().plus(maxWait);
        while (task.isWorking() && Instant.now().isBefore(deadline)) {
            sleep(Duration.ofSeconds(properties.getPollIntervalSeconds()));
            task = latest.apply(task.id());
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
