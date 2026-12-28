package com.harding.hestia.service.agent;

import com.harding.hestia.entity.agent.AgentCheck;
import com.harding.hestia.entity.agent.HouseholdAgent;
import com.harding.hestia.repository.HouseholdAgentRepository;
import com.harding.hestia.service.agent.AgentConnections.ChecksRequested;
import com.harding.hestia.service.crypto.Secrets;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.task.TaskExecutor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionalEventListener;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClientException;

import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * Tests a new connection from the outside, and stops at the first thing that is wrong. Hestia uses the agent only
 * after all checks have passed. They cannot prove what the agent lets a Hestia chat do on its own computer.
 */
@Component
class AgentChecks {

    private static final Logger log = LoggerFactory.getLogger(AgentChecks.class);

    private static final Duration REPLY_WAIT = Duration.ofMinutes(4);

    private static final String TEST_MESSAGE = """
            This is a connection test from Hestia. Call the tool hestia__confirm_connection with the code %s. Then \
            answer with one word: done. Do nothing else.""";

    private final HouseholdAgentRepository agents;
    private final AgentProbe probe;
    private final AgentTasks tasks;
    private final TaskExecutor taskExecutor;
    private final TransactionTemplate transaction;

    AgentChecks(HouseholdAgentRepository agents, AgentProbe probe, AgentTasks tasks, TaskExecutor taskExecutor,
                TransactionTemplate transaction) {
        this.agents = agents;
        this.probe = probe;
        this.tasks = tasks;
        this.taskExecutor = taskExecutor;
        this.transaction = transaction;
    }

    /** What is wrong, in words for the member. */
    private static class Failed extends Exception {
        Failed(String problem) {
            super(problem);
        }
    }

    @TransactionalEventListener
    void onRequested(ChecksRequested requested) {
        taskExecutor.execute(() -> run(requested.run()));
    }

    void run(UUID run) {
        AgentConnection connection = transaction.execute(status ->
                agents.lockByCheckRun(run).map(HouseholdAgent::connection).orElse(null));
        if (connection == null) {
            return;
        }
        try {
            for (AgentCheck check : AgentCheck.values()) {
                update(run, agent -> agent.checking(check));
                perform(check, connection, run);
            }
            update(run, agent -> agent.passed(Instant.now()));
        } catch (Failed e) {
            update(run, agent -> agent.failed(e.getMessage()));
        } catch (RuntimeException e) {
            log.warn("The checks of agent run {} broke", run, e);
            update(run, agent -> agent.failed("Something went wrong at Hestia’s end. Please run the checks again."));
        }
    }

    private void perform(AgentCheck check, AgentConnection agent, UUID run) throws Failed {
        try {
            switch (check) {
                case ADDRESS -> requireAnswer(agent);
                case KEY -> requireKey(agent);
                case CONTROL_PAGE -> requireClosedControlPage(agent);
                case REPLY -> requireReply(agent, run);
            }
        } catch (IllegalArgumentException e) {
            throw new Failed(e.getMessage());
        } catch (IOException e) {
            log.info("No answer from {}: {}", agent, e.toString());
            throw new Failed("Nothing answered at that address. Check that your agent is running, and that the address is open to the internet.");
        }
    }

    private void requireAnswer(AgentConnection agent) throws IOException, Failed {
        int status = probe.statusWithKey(agent.a2aUrl(), agent.token());
        if (status == 401 || status == 403) {
            throw new Failed("Your agent didn’t accept Hestia’s key. Check the key, and restart your agent so that it reads it.");
        }
        if (status != 200) {
            throw new Failed("Something answered with error " + status + ", but it isn’t your agent’s message address. It usually ends in /a2a/v1.");
        }
    }

    private void requireKey(AgentConnection agent) throws IOException, Failed {
        for (String wrongKey : new String[]{null, Secrets.random()}) {
            int status = probe.statusWithKey(agent.a2aUrl(), wrongKey);
            if (status != 401 && status != 403) {
                throw new Failed("Your agent answers strangers: it didn’t ask for a key. Take the address offline until that’s fixed.");
            }
        }
    }

    private void requireClosedControlPage(AgentConnection agent) throws IOException, Failed {
        if (probe.showsControlPage(agent.a2aUrl())) {
            throw new Failed("Your agent’s control page is open to the internet. Publish only the message address, /a2a/v1.");
        }
    }

    private void requireReply(AgentConnection agent, UUID run) throws Failed {
        A2aTask reply;
        try {
            reply = tasks.runOn(agent, "hestia-check-" + run, TEST_MESSAGE.formatted(run), REPLY_WAIT);
        } catch (AgentUnavailableException | RestClientException e) {
            log.info("The test message to {} failed: {}", agent, e.toString());
            throw new Failed(e instanceof HttpClientErrorException.Unauthorized
                    ? "Your agent didn’t accept Hestia’s key."
                    : "Your agent took the test message, but something went wrong before it answered.");
        }
        if (reply.isWorking()) {
            throw new Failed("Your agent is there, but it didn’t finish a short test message in time.");
        }
        if (!reply.isCompleted()) {
            throw new Failed("Your agent couldn’t answer a test message. Check that it’s signed in to its AI model.");
        }
        boolean usedTools = Boolean.TRUE.equals(transaction.execute(status ->
                agents.lockByCheckRun(run).map(HouseholdAgent::isConfirmed).orElse(false)));
        if (!usedTools) {
            throw new Failed("Your agent answered, but it didn’t use Hestia’s tools. Check the tools address and token, and that chats may use hestia__* tools.");
        }
    }

    /** Does nothing when a newer run has started, or when the member disconnected the agent. */
    private void update(UUID run, Consumer<HouseholdAgent> change) {
        transaction.executeWithoutResult(status -> agents.lockByCheckRun(run).ifPresent(change));
    }
}
