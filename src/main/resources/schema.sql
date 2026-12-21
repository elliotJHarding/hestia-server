-- Runs after Hibernate's ddl-auto=update, which never changes a check constraint that exists. A table that was
-- made with an enum column refuses the enum's newer values, so such a constraint goes. The entity guards the values.
alter table if exists chat_conversation drop constraint if exists chat_conversation_task_check;
