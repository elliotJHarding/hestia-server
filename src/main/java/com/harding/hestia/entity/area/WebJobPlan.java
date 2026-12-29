package com.harding.hestia.entity.area;

import com.harding.hestia.service.crypto.EncryptedTextConverter;
import com.harding.hestia.entity.agent.UnattendedRun;
import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * What the household's agent wrote for a web job, before the member approves it: the brief with the details that a
 * website will ask for, and the questions that only the member can answer. Only that member sees it, because the
 * agent can look in their inbox for it.
 */
@Entity
@Table(indexes = @Index(name = "idx_web_job_plan_todo", columnList = "todo_id, started_at"))
public class WebJobPlan extends UnattendedRun {

    @ManyToOne(optional = false)
    @JoinColumn(name = "todo_id")
    @OnDelete(action = OnDeleteAction.CASCADE)
    private Todo todo;

    @ManyToOne(optional = false)
    @JoinColumn(name = "member_id")
    private AppUser member;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String brief;

    /** One on each line. */
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String questions;

    protected WebJobPlan() {
    }

    public WebJobPlan(Todo todo, AppUser member, Instant now) {
        super(now);
        this.todo = todo;
        this.member = member;
    }

    public void write(String brief, List<String> questions) {
        this.brief = brief;
        this.questions = String.join("\n", questions);
    }

    @Override
    public String a2aContextId() {
        return "hestia-web-job-plan-" + getId();
    }

    @Override
    public UUID householdId() {
        return todo.getHousehold().getUuid();
    }

    public Todo getTodo() { return todo; }
    public AppUser getMember() { return member; }
    public String getBrief() { return brief; }
    public List<String> getQuestions() { return questions == null ? List.of() : questions.lines().toList(); }
}
