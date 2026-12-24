package com.harding.hestia.entity.mail;

import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A member's consent that the household agent can search and read their inbox.
 * The token itself is the member's {@code GoogleOauthToken} or {@code MicrosoftOauthToken}.
 */
@Entity
public class MailConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(optional = false)
    @JoinColumn(name = "member_id", unique = true)
    private AppUser member;

    /** Null in a row from before Outlook: those are Gmail. */
    @Enumerated(EnumType.STRING)
    @Column(length = 20)
    private MailProviderKind provider;

    @Column(nullable = false)
    private String address;

    @Column(nullable = false)
    private OffsetDateTime connectedAt;

    protected MailConnection() {
    }

    public MailConnection(AppUser member, MailProviderKind provider, String address) {
        this.member = member;
        this.provider = provider;
        this.address = address;
        this.connectedAt = OffsetDateTime.now();
    }

    public UUID getId() {
        return id;
    }

    public AppUser getMember() {
        return member;
    }

    public MailProviderKind getProvider() {
        return provider == null ? MailProviderKind.GMAIL : provider;
    }

    public String getAddress() {
        return address;
    }

    public OffsetDateTime getConnectedAt() {
        return connectedAt;
    }
}
