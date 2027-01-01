-- Runs after Hibernate's ddl-auto=update, which never changes a check constraint that exists. A table that was
-- made with an enum column refuses the enum's newer values, so such a constraint goes. The entity guards the values.
alter table if exists chat_conversation drop constraint if exists chat_conversation_task_check;

-- A sealed value is longer than its plain text, so these columns lose their length limit (EncryptedTextConverter).
alter table if exists chat_conversation alter column title set data type text;
alter table if exists chat_reply_step alter column text set data type text;
alter table if exists incoming_mail alter column sender set data type text;
alter table if exists incoming_mail alter column subject set data type text;
alter table if exists mail_access alter column detail set data type text;
alter table if exists mail_triage alter column summary set data type text;

-- A web job can belong to a chat and have no todo, and it can wait for the member's approval (2027-01-01).
alter table if exists web_job alter column todo_id drop not null;
alter table if exists web_job drop constraint if exists web_job_status_check;
