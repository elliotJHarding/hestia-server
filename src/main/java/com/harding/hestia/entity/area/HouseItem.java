package com.harding.hestia.entity.area;

import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A safety check that repeats, an appliance with its warranty, or a tradesperson: for the House area. */
@Entity
@Table(indexes = @Index(name = "idx_house_item_household", columnList = "household_uuid"))
public class HouseItem {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private HouseItemKind kind;
    @Column(nullable = false)
    private String name;
    /** Make and model, or the person's name. */
    private String detail;
    /** CHECK: last done. APPLIANCE: bought on. CONTACT: last job on. */
    private LocalDate lastDone;
    /** CHECK: next due. APPLIANCE: the warranty ends. */
    private LocalDate dueOn;
    @Enumerated(EnumType.STRING)
    private DateSource dueOnSource;
    @Column(length = 200)
    private String dueOnBasis;
    /** CHECK only: how often it repeats. */
    private Integer everyMonths;
    /** CONTACT only. */
    @Column(length = 40)
    private String phone;
    /** In pounds: the last job, or the price paid. */
    @Column(precision = 10, scale = 2)
    private BigDecimal cost;
    @Column(length = 2000)
    private String notes;

    @Embedded
    private LastChange lastChange;

    protected HouseItem() {
    }

    public HouseItem(FamilyGroup household) {
        this.household = household;
    }

    public UUID getId() { return id; }
    public FamilyGroup getHousehold() { return household; }
    public HouseItemKind getKind() { return kind; }
    public void setKind(HouseItemKind kind) { this.kind = kind; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getDetail() { return detail; }
    public void setDetail(String detail) { this.detail = detail; }
    public LocalDate getLastDone() { return lastDone; }
    public void setLastDone(LocalDate lastDone) { this.lastDone = lastDone; }
    public LocalDate getDueOn() { return dueOn; }
    public void setDueOn(LocalDate dueOn) { this.dueOn = dueOn; }
    public DateSource getDueOnSource() { return dueOnSource; }
    public void setDueOnSource(DateSource dueOnSource) { this.dueOnSource = dueOnSource; }
    public String getDueOnBasis() { return dueOnBasis; }
    public void setDueOnBasis(String dueOnBasis) { this.dueOnBasis = dueOnBasis; }
    public Integer getEveryMonths() { return everyMonths; }
    public void setEveryMonths(Integer everyMonths) { this.everyMonths = everyMonths; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public BigDecimal getCost() { return cost; }
    public void setCost(BigDecimal cost) { this.cost = cost; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public LastChange getLastChange() { return lastChange; }
    public void setLastChange(LastChange lastChange) { this.lastChange = lastChange; }
}
