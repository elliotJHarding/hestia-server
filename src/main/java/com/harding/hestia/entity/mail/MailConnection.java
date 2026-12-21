package com.harding.hestia.entity.mail;

import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;

import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * A member's consent that the household agent can search and read their inbox.
 * The Google token itself is the member's {@code GoogleOauthToken}.
 */
@Entity
public class MailConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(optional = false)
    @JoinColumn(name = "member_id", unique = true)
    private AppUser member;

    @Column(nullable = false)
    private String address;

    @Column(nullable = false)
    private OffsetDateTime connectedAt;

    protected MailConnection() {
    }

    public MailConnection(AppUser member, String address) {
        this.member = member;
        this.address = address;
        this.connectedAt = OffsetDateTime.now();
    }

    public UUID getId() {
        return id;
    }

    public AppUser getMember() {
        return member;
    }

    public String getAddress() {
        return address;
    }

    public OffsetDateTime getConnectedAt() {
        return connectedAt;
    }
}
