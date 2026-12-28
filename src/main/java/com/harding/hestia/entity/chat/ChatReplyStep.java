package com.harding.hestia.entity.chat;

import com.harding.hestia.service.crypto.EncryptedTextConverter;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

/** One thing the agent did while it worked on a reply, for example a mail search. The member sees it while they wait. */
@Entity
@Table(indexes = @Index(name = "idx_chat_reply_step_reply", columnList = "reply_id"))
public class ChatReplyStep {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private ChatMessage reply;

    @Convert(converter = EncryptedTextConverter.class)
    @Column(columnDefinition = "text", nullable = false)
    private String text;

    @Column(nullable = false)
    private Instant createdAt;

    protected ChatReplyStep() {
    }

    public ChatReplyStep(ChatMessage reply, String text) {
        this.reply = reply;
        this.text = text;
        this.createdAt = Instant.now();
    }

    public Long getReplyId() { return reply.getId(); }
    public String getText() { return text; }
}
