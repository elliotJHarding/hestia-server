package com.harding.hestia.entity.mail;

import com.harding.hestia.service.crypto.EncryptedTextConverter;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * One time that the household agent searched or read a member's inbox. The member sees it in the app,
 * and the rate limits count it.
 */
@Entity
@Table(indexes = {
        @Index(name = "idx_mail_access_household_at", columnList = "household_uuid, kind, accessed_at"),
        @Index(name = "idx_mail_access_inbox_at", columnList = "inbox_id, accessed_at")
})
public class MailAccess {

    private static final int MAX_DETAIL = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @ManyToOne(optional = false)
    @JoinColumn(name = "inbox_id")
    private AppUser inbox;

    /** The agent token that made the call. Not a foreign key: the log stays when a member revokes the token. */
    @Column(nullable = false)
    private UUID agentTokenId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    private MailAccessKind kind;

    /** The search query, or the subject of the message read, after the name of the attachment if it was one. */
    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String detail;

    private String messageId;

    private int resultCount;

    @Column(name = "accessed_at", nullable = false)
    private OffsetDateTime accessedAt;

    protected MailAccess() {
    }

    private MailAccess(FamilyGroup household, AppUser inbox, UUID agentTokenId, MailAccessKind kind,
                       String detail, String messageId, int resultCount) {
        this.household = household;
        this.inbox = inbox;
        this.agentTokenId = agentTokenId;
        this.kind = kind;
        this.detail = detail == null || detail.length() <= MAX_DETAIL ? detail : detail.substring(0, MAX_DETAIL);
        this.messageId = messageId;
        this.resultCount = resultCount;
        this.accessedAt = OffsetDateTime.now();
    }

    public static MailAccess search(AppUser inbox, UUID agentTokenId, String query, int resultCount) {
        return new MailAccess(inbox.getFamilyGroup(), inbox, agentTokenId, MailAccessKind.SEARCH, query, null, resultCount);
    }

    public static MailAccess read(AppUser inbox, UUID agentTokenId, String messageId, String subject) {
        return new MailAccess(inbox.getFamilyGroup(), inbox, agentTokenId, MailAccessKind.READ, subject, messageId, 1);
    }

    public UUID getId() {
        return id;
    }

    public AppUser getInbox() {
        return inbox;
    }

    public UUID getAgentTokenId() {
        return agentTokenId;
    }

    public MailAccessKind getKind() {
        return kind;
    }

    public String getDetail() {
        return detail;
    }

    public String getMessageId() {
        return messageId;
    }

    public int getResultCount() {
        return resultCount;
    }

    public OffsetDateTime getAccessedAt() {
        return accessedAt;
    }
}
