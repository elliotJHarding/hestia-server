package com.harding.hestia.entity.calendar;

import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;

import java.time.Instant;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * A change to a member's own event, which Hestia makes only after a member approves it. The current fields show the
 * event as it was, and a null new field means no change.
 */
@Entity
@Table(indexes = @Index(name = "idx_calendar_proposal_household", columnList = "household_uuid"))
public class CalendarProposal {

    public enum Kind { CHANGE, CANCEL }

    public enum Status {
        WAITING, APPROVED, DECLINED,
        /** A newer proposal replaced it, or the event changed after Hestia proposed it. */
        OUT_OF_DATE
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Kind kind;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status = Status.WAITING;

    @Column(nullable = false)
    private String calendarId;
    @Column(nullable = false)
    private String calendarName;
    @Column(nullable = false, length = 1024)
    private String eventId;
    /** The event as it was when Hestia proposed the change. */
    @Column(nullable = false)
    private String fingerprint;

    @Column(nullable = false, length = 1024)
    private String currentTitle;
    private boolean currentAllDay;
    @Column(nullable = false)
    private LocalDateTime currentStart;
    @Column(nullable = false)
    private LocalDateTime currentEnd;

    @Column(length = 1024)
    private String newTitle;
    private Boolean newAllDay;
    private LocalDateTime newStart;
    private LocalDateTime newEnd;
    @Column(length = 1024)
    private String newLocation;
    @Column(length = 2000)
    private String newNotes;
    private String newCalendarId;
    private String newCalendarName;

    @Column(length = 500)
    private String reason;

    @Column(nullable = false)
    private Instant proposedAt;
    private Instant decidedAt;
    private String decidedBy;

    protected CalendarProposal() {
    }

    public CalendarProposal(FamilyGroup household, Kind kind, String reason) {
        this.household = household;
        this.kind = kind;
        this.reason = reason;
        this.proposedAt = Instant.now();
    }

    public CalendarProposal about(String calendarId, String calendarName, String eventId, String fingerprint) {
        this.calendarId = calendarId;
        this.calendarName = calendarName;
        this.eventId = eventId;
        this.fingerprint = fingerprint;
        return this;
    }

    public CalendarProposal current(String title, boolean allDay, LocalDateTime start, LocalDateTime end) {
        this.currentTitle = title;
        this.currentAllDay = allDay;
        this.currentStart = start;
        this.currentEnd = end;
        return this;
    }

    public CalendarProposal changeWords(String title, String location, String notes) {
        this.newTitle = title;
        this.newLocation = location;
        this.newNotes = notes;
        return this;
    }

    public CalendarProposal changeTime(boolean allDay, LocalDateTime start, LocalDateTime end) {
        this.newAllDay = allDay;
        this.newStart = start;
        this.newEnd = end;
        return this;
    }

    public CalendarProposal changeCalendar(String calendarId, String calendarName) {
        this.newCalendarId = calendarId;
        this.newCalendarName = calendarName;
        return this;
    }

    public void decide(Status status, String by) {
        this.status = status;
        this.decidedBy = by;
        this.decidedAt = Instant.now();
    }

    public UUID getId() { return id; }
    public FamilyGroup getHousehold() { return household; }
    public Kind getKind() { return kind; }
    public Status getStatus() { return status; }
    public String getCalendarId() { return calendarId; }
    public String getCalendarName() { return calendarName; }
    public String getEventId() { return eventId; }
    public String getFingerprint() { return fingerprint; }
    public String getCurrentTitle() { return currentTitle; }
    public boolean isCurrentAllDay() { return currentAllDay; }
    public LocalDateTime getCurrentStart() { return currentStart; }
    public LocalDateTime getCurrentEnd() { return currentEnd; }
    public String getNewTitle() { return newTitle; }
    public Boolean getNewAllDay() { return newAllDay; }
    public LocalDateTime getNewStart() { return newStart; }
    public LocalDateTime getNewEnd() { return newEnd; }
    public String getNewLocation() { return newLocation; }
    public String getNewNotes() { return newNotes; }
    public String getNewCalendarId() { return newCalendarId; }
    public String getNewCalendarName() { return newCalendarName; }
    public String getReason() { return reason; }
}
