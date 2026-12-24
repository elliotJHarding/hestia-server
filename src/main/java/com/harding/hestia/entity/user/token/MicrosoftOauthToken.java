package com.harding.hestia.entity.user.token;

import com.harding.hestia.service.crypto.EncryptedStringConverter;
import jakarta.persistence.*;

import java.time.Instant;

/** A member's Microsoft grant to read their Outlook inbox. The tokens are encrypted at rest. */
@Entity
public class MicrosoftOauthToken {

    @Id
    private Long memberId;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(columnDefinition = "bytea", nullable = false)
    private String accessToken;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(columnDefinition = "bytea", nullable = false)
    private String refreshToken;

    @Column(nullable = false)
    private Instant expiresAt;

    protected MicrosoftOauthToken() {
    }

    public MicrosoftOauthToken(Long memberId, String accessToken, String refreshToken, Instant expiresAt) {
        this.memberId = memberId;
        this.accessToken = accessToken;
        this.refreshToken = refreshToken;
        this.expiresAt = expiresAt;
    }

    public String getAccessToken() { return accessToken; }
    public String getRefreshToken() { return refreshToken; }
    public Instant getExpiresAt() { return expiresAt; }
}
