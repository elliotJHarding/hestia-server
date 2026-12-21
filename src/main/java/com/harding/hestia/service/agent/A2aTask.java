package com.harding.hestia.service.agent;

/**
 * The parts of an A2A task that the chat needs.
 *
 * @param replyText the text of the task's artifacts, or null when it has none
 */
public record A2aTask(String id, String state, String replyText) {

    public boolean isWorking() {
        return "TASK_STATE_WORKING".equals(state) || "TASK_STATE_SUBMITTED".equals(state);
    }

    public boolean isCompleted() {
        return "TASK_STATE_COMPLETED".equals(state);
    }
}
