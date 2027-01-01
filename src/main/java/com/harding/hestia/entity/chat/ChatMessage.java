package com.harding.hestia.entity.chat;

import com.harding.hestia.service.crypto.EncryptedTextConverter;
import jakarta.persistence.*;
import org.hibernate.annotations.ColumnDefault;

import java.time.Instant;

@Entity
public class ChatMessage {

    public enum Author { MEMBER, AGENT }

    public enum Status { COMPLETE, PENDING, FAILED }

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false)
    private ChatConversation conversation;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Author author;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text")
    private String text;

    @Column(nullable = false)
    private Instant createdAt;

    /** Hestia's browser found this. Its words come from websites, and the agent has not seen them yet. */
    @Column(nullable = false)
    @ColumnDefault("false")
    private boolean fromWeb;

    /** When a screen first showed this agent reply to the member. Null until then. */
    private Instant seenAt;

    protected ChatMessage() {
    }

    private ChatMessage(ChatConversation conversation, Author author, Status status, String text) {
        this.conversation = conversation;
        this.author = author;
        this.status = status;
        this.text = text;
        this.createdAt = Instant.now();
    }

    static ChatMessage fromMember(ChatConversation conversation, String text) {
        return new ChatMessage(conversation, Author.MEMBER, Status.COMPLETE, text);
    }

    static ChatMessage pendingAgentReply(ChatConversation conversation) {
        return new ChatMessage(conversation, Author.AGENT, Status.PENDING, null);
    }

    static ChatMessage foundOnTheWeb(ChatConversation conversation, String text) {
        ChatMessage message = new ChatMessage(conversation, Author.AGENT, Status.COMPLETE, text);
        message.fromWeb = true;
        return message;
    }

    public void complete(String replyText) {
        this.text = replyText;
        this.status = Status.COMPLETE;
    }

    /** The reason is shown to the member in place of a reply. */
    public void fail(String reason) {
        this.text = reason;
        this.status = Status.FAILED;
    }

    public boolean isCompletedAgentReply() {
        return author == Author.AGENT && status == Status.COMPLETE;
    }

    /** A screen showed the reply to the member. Does nothing for a pending reply: there is nothing to see yet. */
    public void seen(Instant at) {
        if (author == Author.AGENT && !isPending() && seenAt == null) {
            seenAt = at;
        }
    }

    public boolean isFromWeb() {
        return fromWeb;
    }

    /** The agent wrote it, so the agent knows all that came before it. */
    public boolean isAgentsOwnReply() {
        return isCompletedAgentReply() && !fromWeb;
    }

    public boolean isSeen() {
        return seenAt != null;
    }

    public boolean isPending() {
        return status == Status.PENDING;
    }

    public Long getId() { return id; }
    public ChatConversation getConversation() { return conversation; }
    public Author getAuthor() { return author; }
    public Status getStatus() { return status; }
    public String getText() { return text; }
    public Instant getCreatedAt() { return createdAt; }
}
