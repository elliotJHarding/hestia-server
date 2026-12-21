package com.harding.hestia.entity.calendar;

import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/** A member's consent that Hestia manages events with their Google account, not only reads them. */
@Entity
public class CalendarConnection {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(optional = false)
    @JoinColumn(name = "member_id", unique = true)
    private AppUser member;

    @Column(nullable = false)
    private Instant connectedAt;

    protected CalendarConnection() {
    }

    public CalendarConnection(AppUser member, Instant connectedAt) {
        this.member = member;
        this.connectedAt = connectedAt;
    }

    public AppUser getMember() { return member; }
    public Instant getConnectedAt() { return connectedAt; }
}
