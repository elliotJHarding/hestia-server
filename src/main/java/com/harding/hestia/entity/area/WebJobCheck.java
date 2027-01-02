package com.harding.hestia.entity.area;

import com.harding.hestia.entity.agent.UnattendedRun;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;
import java.util.UUID;

/** The household's agent looks for the answers to a page's questions, before the member sees them. */
@Entity
public class WebJobCheck extends UnattendedRun {

    @ManyToOne(optional = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private WebJob job;

    protected WebJobCheck() {
    }

    public WebJobCheck(WebJob job, Instant now) {
        super(now);
        this.job = job;
    }

    @Override
    public String a2aContextId() {
        return "hestia-web-job-check-" + getId();
    }

    @Override
    public UUID householdId() {
        return job.getHousehold().getUuid();
    }

    public WebJob getJob() { return job; }
}
