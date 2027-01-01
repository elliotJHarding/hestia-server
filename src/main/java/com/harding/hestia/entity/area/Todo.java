package com.harding.hestia.entity.area;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One thing that a household member must do. It can name the one car, policy, house item, bill or trip that it is about.
 * A closed todo stays stored, so that the agent or a rule does not make the same todo again.
 */
@Entity
@Table(indexes = @Index(name = "idx_todo_household", columnList = "household_uuid"))
public class Todo {

    /** Why a todo closed. */
    public enum Closed {
        /** A member, or the agent from an email, did it. */
        DONE,
        /** The need went away, for example a member saved a new MOT date, or a member removed the todo. */
        NOT_NEEDED
    }

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Column(nullable = false)
    private String title;
    @Column(length = 2000)
    private String notes;
    /** What Hestia found or drafted for this todo. Members write in notes, so the two stay apart. */
    @Column(length = 2000)
    private String prepared;
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TodoKind kind;
    private LocalDate dueOn;
    /** In pounds. */
    @Column(precision = 10, scale = 2)
    private BigDecimal amount;
    @ManyToOne
    private Vehicle vehicle;
    @ManyToOne
    private InsurancePolicy policy;
    @ManyToOne
    private HouseItem houseItem;
    @ManyToOne
    private Bill bill;
    @ManyToOne
    private Trip trip;
    /** The member who does it. Null for anyone. */
    @ManyToOne
    private AppUser assignee;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private TodoOrigin origin;
    /**
     * What made the todo, so that the same thing does not make it again: a rule and its date, or an email and
     * the todo's kind. Null for a member's todo.
     */
    private String sourceKey;
    /** Why the todo exists, like "Aviva Zero email, 22 Jul 2026". */
    @Column(length = 500)
    private String basis;

    @Column(nullable = false)
    private LocalDate createdOn;
    private LocalDate closedOn;
    @Enumerated(EnumType.STRING)
    private Closed closedBecause;
    private String closedBy;

    /** The member whose email made the todo, until their phone was told of it. Null when nobody waits to hear. */
    @ManyToOne
    private AppUser memberToTell;

    @Embedded
    private LastChange lastChange;

    protected Todo() {
    }

    public Todo(FamilyGroup household, TodoOrigin origin, LocalDate createdOn) {
        this.household = household;
        this.origin = origin;
        this.createdOn = createdOn;
    }

    public boolean isOpen() {
        return closedOn == null;
    }

    public void close(Closed because, String by, LocalDate on) {
        closedBecause = because;
        closedBy = by;
        closedOn = on;
    }

    public void reopen() {
        closedBecause = null;
        closedBy = null;
        closedOn = null;
    }

    public UUID getId() { return id; }
    public FamilyGroup getHousehold() { return household; }
    public String getTitle() { return title; }
    public void setTitle(String title) { this.title = title; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public String getPrepared() { return prepared; }
    public void setPrepared(String prepared) { this.prepared = prepared; }
    public TodoKind getKind() { return kind; }
    public void setKind(TodoKind kind) { this.kind = kind; }
    public LocalDate getDueOn() { return dueOn; }
    public void setDueOn(LocalDate dueOn) { this.dueOn = dueOn; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public Vehicle getVehicle() { return vehicle; }
    public void setVehicle(Vehicle vehicle) { this.vehicle = vehicle; }
    public InsurancePolicy getPolicy() { return policy; }
    public void setPolicy(InsurancePolicy policy) { this.policy = policy; }
    public HouseItem getHouseItem() { return houseItem; }
    public void setHouseItem(HouseItem houseItem) { this.houseItem = houseItem; }
    public Bill getBill() { return bill; }
    public void setBill(Bill bill) { this.bill = bill; }
    public Trip getTrip() { return trip; }
    public void setTrip(Trip trip) { this.trip = trip; }
    public AppUser getAssignee() { return assignee; }
    public void setAssignee(AppUser assignee) { this.assignee = assignee; }
    public TodoOrigin getOrigin() { return origin; }
    public String getSourceKey() { return sourceKey; }
    public void setSourceKey(String sourceKey) { this.sourceKey = sourceKey; }
    public String getBasis() { return basis; }
    public void setBasis(String basis) { this.basis = basis; }
    public AppUser getMemberToTell() { return memberToTell; }
    public void setMemberToTell(AppUser memberToTell) { this.memberToTell = memberToTell; }
    public LocalDate getCreatedOn() { return createdOn; }
    public LocalDate getClosedOn() { return closedOn; }
    public Closed getClosedBecause() { return closedBecause; }
    public String getClosedBy() { return closedBy; }
    public LastChange getLastChange() { return lastChange; }
    public void setLastChange(LastChange lastChange) { this.lastChange = lastChange; }
}
