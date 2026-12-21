package com.harding.hestia.entity.calendar;

import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDate;
import java.util.UUID;

/**
 * An event that Hestia added to a Google calendar. The fingerprint is the event as Hestia last wrote it: when the
 * event no longer matches it, a member edited the event, and it is theirs.
 */
@Entity
@Table(indexes = @Index(name = "idx_hestia_event_household", columnList = "household_uuid"))
public class HestiaEvent {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Column(nullable = false)
    private String calendarId;
    @Column(nullable = false, length = 1024)
    private String eventId;
    @Column(nullable = false)
    private String fingerprint;

    /** The email that it came from, and its first day then: one email makes at most one event for each day. */
    private String sourceEmailId;
    @Column(nullable = false)
    private LocalDate addedForDay;

    @Column(nullable = false)
    private Instant addedAt;

    protected HestiaEvent() {
    }

    public HestiaEvent(FamilyGroup household, String calendarId, String eventId, String fingerprint,
                       String sourceEmailId, LocalDate addedForDay) {
        this.household = household;
        this.calendarId = calendarId;
        this.eventId = eventId;
        this.fingerprint = fingerprint;
        this.sourceEmailId = sourceEmailId;
        this.addedForDay = addedForDay;
        this.addedAt = Instant.now();
    }

    public void written(String calendarId, String fingerprint) {
        this.calendarId = calendarId;
        this.fingerprint = fingerprint;
    }

    public String getCalendarId() { return calendarId; }
    public String getEventId() { return eventId; }
    public String getFingerprint() { return fingerprint; }
}
