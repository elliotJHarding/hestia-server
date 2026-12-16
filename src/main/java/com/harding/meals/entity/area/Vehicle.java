package com.harding.meals.entity.area;

import com.harding.meals.entity.user.FamilyGroup;
import jakarta.persistence.*;

import java.time.LocalDate;
import java.util.UUID;

/** A household car, for the Cars area. */
@Entity
@Table(indexes = @Index(name = "idx_vehicle_household", columnList = "household_uuid"))
public class Vehicle {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Column(nullable = false)
    private String name;
    private String registration;
    /** A member's name, as the household writes it. */
    private String mainDriver;
    private Integer mileageKm;
    private LocalDate motDue;
    private LocalDate serviceDue;
    private Integer serviceDueKm;
    private LocalDate roadTaxDue;
    @Column(length = 2000)
    private String notes;

    @Embedded
    private LastChange lastChange;

    protected Vehicle() {
    }

    public Vehicle(FamilyGroup household) {
        this.household = household;
    }

    public UUID getId() { return id; }
    public FamilyGroup getHousehold() { return household; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getRegistration() { return registration; }
    public void setRegistration(String registration) { this.registration = registration; }
    public String getMainDriver() { return mainDriver; }
    public void setMainDriver(String mainDriver) { this.mainDriver = mainDriver; }
    public Integer getMileageKm() { return mileageKm; }
    public void setMileageKm(Integer mileageKm) { this.mileageKm = mileageKm; }
    public LocalDate getMotDue() { return motDue; }
    public void setMotDue(LocalDate motDue) { this.motDue = motDue; }
    public LocalDate getServiceDue() { return serviceDue; }
    public void setServiceDue(LocalDate serviceDue) { this.serviceDue = serviceDue; }
    public Integer getServiceDueKm() { return serviceDueKm; }
    public void setServiceDueKm(Integer serviceDueKm) { this.serviceDueKm = serviceDueKm; }
    public LocalDate getRoadTaxDue() { return roadTaxDue; }
    public void setRoadTaxDue(LocalDate roadTaxDue) { this.roadTaxDue = roadTaxDue; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public LastChange getLastChange() { return lastChange; }
    public void setLastChange(LastChange lastChange) { this.lastChange = lastChange; }
}
