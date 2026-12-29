package com.harding.hestia.entity.mail;

import com.harding.hestia.entity.agent.UnattendedRun;
import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * One batch of a member's new mail that the agent goes through with nobody watching. The member sees each
 * triage, with the agent's summary, in the app.
 */
@Entity
@Table(indexes = @Index(name = "idx_mail_triage_member", columnList = "member_id, last_started_at"))
public class MailTriage extends UnattendedRun {

    @ManyToOne(optional = false)
    @JoinColumn(name = "member_id")
    private AppUser member;

    private int mailCount;

    protected MailTriage() {
    }

    public MailTriage(AppUser member, int mailCount, Instant now) {
        super(now);
        this.member = member;
        this.mailCount = mailCount;
    }

    @Override
    public String a2aContextId() {
        return "hestia-triage-" + getId();
    }

    @Override
    public UUID householdId() {
        return member.getFamilyGroup().getUuid();
    }

    public AppUser getMember() { return member; }
    public int getMailCount() { return mailCount; }
}
