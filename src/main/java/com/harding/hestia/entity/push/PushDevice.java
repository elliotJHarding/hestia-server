package com.harding.hestia.entity.push;

import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.Instant;

/** A phone that gets push notifications for its member, by its FCM registration token. */
@Entity
@Table(indexes = @Index(name = "idx_push_device_owner", columnList = "owner_id"))
public class PushDevice {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(nullable = false, unique = true, length = 4096)
    private String token;

    @ManyToOne(optional = false, fetch = FetchType.LAZY)
    @OnDelete(action = OnDeleteAction.CASCADE)
    private AppUser owner;

    @Column(nullable = false)
    private Instant registeredAt;

    protected PushDevice() {
    }

    public PushDevice(String token, AppUser owner) {
        this.token = token;
        registerTo(owner);
    }

    /** A phone that another member signs in on moves to that member. */
    public void registerTo(AppUser owner) {
        this.owner = owner;
        this.registeredAt = Instant.now();
    }

    public String getToken() { return token; }
}
