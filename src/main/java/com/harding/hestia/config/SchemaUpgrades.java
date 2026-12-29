package com.harding.hestia.config;

import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * Schema changes that Hibernate's ddl-auto=update cannot make. The project has no migration tool.
 * Each statement must be safe to run at every start.
 */
@Component
class SchemaUpgrades implements ApplicationRunner {

    private final JdbcTemplate jdbc;

    SchemaUpgrades(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @Override
    public void run(ApplicationArguments args) {
        // Hibernate made this check from the PolicyKind values at the time, and does not change it when a kind
        // is added (BREAKDOWN and HOME_EMERGENCY, 2026-12-20). The server checks the kind, so the database does
        // not need to.
        jdbc.execute("alter table insurance_policy drop constraint if exists insurance_policy_kind_check");
        // The same for ChatTask (CAR_PICTURE and HOUSE_PICTURE, 2026-12-20).
        jdbc.execute("alter table chat_conversation drop constraint if exists chat_conversation_task_check");
        // The same for TodoKind (WARRANTY and METER_READING, 2026-12-20).
        jdbc.execute("alter table todo drop constraint if exists todo_kind_check");
        // The same for AgentTokenClass (RUNNER, 2026-12-29).
        jdbc.execute("alter table agent_token drop constraint if exists agent_token_token_class_check");
        // Problem items moved from a JSON list on the car to todos, and a failed payment moved from the policy
        // status to a PAYMENT todo (2026-12-20). The branch held the only data, which moved by hand before this ran.
        jdbc.execute("alter table vehicle drop column if exists attention");
        jdbc.execute("alter table insurance_policy drop column if exists status_source");
    }
}
