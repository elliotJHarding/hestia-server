package com.harding.hestia.entity.user.token;

import com.google.api.client.auth.oauth2.StoredCredential;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.crypto.EncryptedStringConverter;
import jakarta.persistence.*;

import java.io.Serializable;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;

@Entity
@Table(indexes = {
        @Index(name = "idx_google_oauth_token_user", columnList = "user_id"),
        @Index(name = "idx_google_oauth_token_expires", columnList = "expires")
})
public class GoogleOauthToken implements Serializable {
    @Id
    private String id;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(columnDefinition = "bytea")
    private String accessToken;

    @Convert(converter = EncryptedStringConverter.class)
    @Column(columnDefinition = "bytea")
    private String refreshToken;

    private OffsetDateTime created;
    private OffsetDateTime expires;

    @ManyToOne
    private AppUser user;

    public GoogleOauthToken() {
    }

    public GoogleOauthToken(AppUser user, StoredCredential credential) {
        this.id = user.getEmail();
        this.accessToken = credential.getAccessToken();
        this.refreshToken = credential.getRefreshToken();
        this.created = OffsetDateTime.now();
        this.expires = OffsetDateTime.ofInstant(Instant.ofEpochMilli(credential.getExpirationTimeMilliseconds()), ZoneId.systemDefault());
        this.user = user;
    }

    public StoredCredential getStoredCredential() {
        StoredCredential credential = new StoredCredential();
        credential.setAccessToken(this.accessToken);
        credential.setRefreshToken(this.refreshToken);
        credential.setExpirationTimeMilliseconds(expires.toInstant().toEpochMilli());
        return credential;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getAccessToken() {
        return accessToken;
    }

    public void setAccessToken(String accessToken) {
        this.accessToken = accessToken;
    }

    public String getRefreshToken() {
        return refreshToken;
    }

    public void setRefreshToken(String refreshToken) {
        this.refreshToken = refreshToken;
    }

    public OffsetDateTime getCreated() {
        return created;
    }

    public void setCreated(OffsetDateTime created) {
        this.created = created;
    }

    public OffsetDateTime getExpires() {
        return expires;
    }

    public void setExpires(OffsetDateTime expires) {
        this.expires = expires;
    }

    public AppUser getUser() {
        return user;
    }

    public void setUser(AppUser user) {
        this.user = user;
    }
}
