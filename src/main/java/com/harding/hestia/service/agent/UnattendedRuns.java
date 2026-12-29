package com.harding.hestia.service.agent;

import com.harding.hestia.entity.agent.UnattendedRun;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskExecutor;
import org.springframework.data.repository.CrudRepository;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Function;

/** Gives a stored run to the agent on another thread, and stores how it ends. */
@Component
public class UnattendedRuns {

    private static final Duration MAX_WAIT = Duration.ofMinutes(10);
    private static final Logger log = LoggerFactory.getLogger(UnattendedRuns.class);

    private final AgentTasks agentTasks;
    private final TaskExecutor taskExecutor;
    private final TransactionTemplate transaction;

    /** The runs that a thread of this server works on. A RUNNING run that is not here lost its thread to a restart. */
    private final Set<UUID> inProgress = ConcurrentHashMap.newKeySet();

    public UnattendedRuns(AgentTasks agentTasks, TaskExecutor taskExecutor, TransactionTemplate transaction) {
        this.agentTasks = agentTasks;
        this.taskExecutor = taskExecutor;
        this.transaction = transaction;
    }

    /** Does nothing when the run is already in progress. messageFor writes the agent's task, in a transaction. */
    public <T extends UnattendedRun> void runLater(UUID id, CrudRepository<T, UUID> runs, Function<T, String> messageFor) {
        if (inProgress.add(id)) {
            taskExecutor.execute(() -> run(id, runs, messageFor));
        }
    }

    private record AgentRequest(UUID householdId, String contextId, String messageId, String message) {
    }

    private <T extends UnattendedRun> void run(UUID id, CrudRepository<T, UUID> runs, Function<T, String> messageFor) {
        try {
            Optional<AgentRequest> request = transaction.execute(status -> runs.findById(id)
                    .map(run -> new AgentRequest(run.householdId(), run.a2aContextId(), run.a2aMessageId(), messageFor.apply(run))));
            if (request.isPresent()) {
                A2aTask task = agentTasks.run(request.get().householdId(), request.get().contextId(),
                        request.get().messageId(), request.get().message(), MAX_WAIT);
                update(id, runs, run -> {
                    if (task.isCompleted()) {
                        run.done(task.replyText(), Instant.now());
                    } else {
                        log.warn("{} ended in agent state {}", run.a2aContextId(), task.state());
                        run.agentFailed(Instant.now());
                    }
                });
            }
        } catch (RuntimeException e) {
            log.warn("Could not reach the agent for run {}. It waits for the next try", id, e);
            update(id, runs, UnattendedRun::agentUnreachable);
        } finally {
            inProgress.remove(id);
        }
    }

    /** Does nothing when the run is gone, for example because the member disconnected the inbox. */
    private <T extends UnattendedRun> void update(UUID id, CrudRepository<T, UUID> runs, Consumer<T> change) {
        transaction.executeWithoutResult(status -> runs.findById(id).ifPresent(change));
    }
}
