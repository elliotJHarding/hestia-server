package com.harding.hestia.entity.mail;

import com.harding.hestia.service.crypto.EncryptedTextConverter;
import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/** A new message in a watched inbox: its headers only. It waits until a triage takes it. */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"inbox_id", "message_id"}))
public class IncomingMail {

    private static final int MAX_HEADER = 500;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "inbox_id")
    private AppUser inbox;

    @Column(name = "message_id", nullable = false)
    private String messageId;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String sender;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String subject;

    private Instant receivedAt;

    @Column(nullable = false)
    private Instant queuedAt;

    /** Null while the message waits. */
    @ManyToOne
    private MailTriage triage;

    protected IncomingMail() {
    }

    public IncomingMail(AppUser inbox, String messageId, String sender, String subject, Instant receivedAt, Instant queuedAt) {
        this.inbox = inbox;
        this.messageId = messageId;
        this.sender = shortened(sender);
        this.subject = shortened(subject);
        this.receivedAt = receivedAt;
        this.queuedAt = queuedAt;
    }

    public void takenBy(MailTriage triage) {
        this.triage = triage;
    }

    private static String shortened(String header) {
        return header == null || header.length() <= MAX_HEADER ? header : header.substring(0, MAX_HEADER);
    }

    public AppUser getInbox() { return inbox; }
    public String getMessageId() { return messageId; }
    public String getSender() { return sender; }
    public String getSubject() { return subject; }
    public Instant getReceivedAt() { return receivedAt; }
    public Instant getQueuedAt() { return queuedAt; }
}
