package com.harding.hestia.entity.chat;

import com.harding.hestia.service.crypto.EncryptedBytesConverter;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.util.UUID;

/** A picture that a member sent with a chat message, as {@link com.harding.hestia.service.chat.Photo} makes it. */
@Entity
@Table(indexes = @Index(name = "idx_chat_picture_message", columnList = "message_id"))
public class ChatPicture {

    private static final int MAX_SEALED_BYTES = 8_000_000;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private ChatMessage message;

    /** The place among the message's pictures, from 0. */
    @Column(nullable = false)
    private int position;

    @Convert(converter = EncryptedBytesConverter.class)
    @Column(nullable = false, length = MAX_SEALED_BYTES)
    private byte[] jpeg;

    protected ChatPicture() {
    }

    public ChatPicture(ChatMessage message, int position, byte[] jpeg) {
        this.message = message;
        this.position = position;
        this.jpeg = jpeg;
    }

    public UUID getId() { return id; }
    public byte[] getJpeg() { return jpeg; }
}
