package com.harding.hestia.entity.mail;

import com.harding.hestia.entity.user.AppUser;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/** A member's choice that Hestia watches their inbox for new mail, and how far it has looked. */
@Entity
public class MailWatch {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(optional = false)
    @JoinColumn(name = "member_id", unique = true)
    private AppUser member;

    private boolean enabled;

    /** The mail provider's position in the inbox. Mail after it is new. */
    private String position;

    private Instant checkedAt;

    /** When Google first refused the member's grant. Null while Hestia can read the inbox. */
    private Instant accessLostAt;

    /** When the member was told that access was lost. */
    private Instant accessLostToldAt;

    protected MailWatch() {
    }

    public MailWatch(AppUser member) {
        this.member = member;
    }

    /** Watches for the mail that arrives after the position: there is no backlog. */
    public void turnOn(String position, Instant now) {
        enabled = true;
        checked(position, now);
    }

    public void turnOff() {
        enabled = false;
    }

    public void checked(String position, Instant at) {
        this.position = position;
        this.checkedAt = at;
        accessRestored();
    }

    public void accessLost(Instant at) {
        if (accessLostAt == null) {
            accessLostAt = at;
        }
    }

    /** The position stays, so the next check finds the mail that arrived while access was lost. */
    public void accessRestored() {
        accessLostAt = null;
        accessLostToldAt = null;
    }

    public void toldAccessLost(Instant at) {
        accessLostToldAt = at;
    }

    public UUID getId() { return id; }
    public AppUser getMember() { return member; }
    public boolean isEnabled() { return enabled; }
    public String getPosition() { return position; }
    public Instant getCheckedAt() { return checkedAt; }
    public boolean isAccessLost() { return accessLostAt != null; }
}
