package com.harding.hestia.entity.area;

import com.harding.hestia.service.crypto.EncryptedBytesConverter;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.util.UUID;

/**
 * A member's photo in an area that the agent made. It is a copy of a chat picture: the chat is private to one member,
 * and the whole household sees the area.
 */
@Entity
@Table(indexes = @Index(name = "idx_area_picture_area", columnList = "area_id"))
public class AreaPicture {

    private static final int MAX_SEALED_BYTES = 8_000_000;

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private CustomArea area;

    @Convert(converter = EncryptedBytesConverter.class)
    @Column(nullable = false, length = MAX_SEALED_BYTES)
    private byte[] jpeg;

    protected AreaPicture() {
    }

    public AreaPicture(CustomArea area, byte[] jpeg) {
        this.area = area;
        this.jpeg = jpeg;
    }

    public UUID getId() { return id; }
    public byte[] getJpeg() { return jpeg; }
}
