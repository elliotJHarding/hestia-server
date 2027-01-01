package com.harding.hestia.entity.calendar;

import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

/**
 * What one of the household's Google calendars is for. The agent infers it from the calendar's events, and a member
 * corrects it in the app or in a chat.
 */
@Entity
@Table(uniqueConstraints = @UniqueConstraint(columnNames = {"household_uuid", "calendar_id"}))
public class CalendarNote {

    public enum Use {
        /** Hestia reads it, and adds events to it. */
        EVENTS,
        /** Hestia only reads it, for example public holidays. */
        READ_ONLY,
        /** Hestia does not read it. */
        IGNORED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Column(name = "calendar_id", nullable = false)
    private String calendarId;

    /** Empty when a member chose the use and said nothing more. */
    @Column(nullable = false, length = 500)
    private String purpose;

    @Enumerated(EnumType.STRING)
    @Column(name = "calendar_use", nullable = false)
    private Use use;

    /** A member said it, so the agent cannot replace it with what it infers. */
    private boolean saidByMember;

    @Column(nullable = false)
    private Instant changedAt;

    protected CalendarNote() {
    }

    public CalendarNote(FamilyGroup household, String calendarId) {
        this.household = household;
        this.calendarId = calendarId;
    }

    public void write(String purpose, Use use, boolean saidByMember, Instant at) {
        this.purpose = purpose;
        this.use = use;
        this.saidByMember = saidByMember;
        this.changedAt = at;
    }

    public String getCalendarId() { return calendarId; }
    public String getPurpose() { return purpose; }
    public boolean hasPurpose() { return !purpose.isBlank(); }
    public Use getUse() { return use; }
    public boolean isSaidByMember() { return saidByMember; }
}
