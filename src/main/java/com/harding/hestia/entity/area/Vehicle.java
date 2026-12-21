package com.harding.hestia.entity.area;

import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;

import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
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
    @Column(name = "first_registered_year")
    private Integer year;
    private String colour;
    private String fuel;
    private Integer mileageKm;
    /** When the mileage was read, for example at the last MOT. */
    private LocalDate mileageOn;
    private LocalDate motDue;
    @Enumerated(EnumType.STRING)
    private DateSource motDueSource;
    /** Why the date is what it is, for example "DVLA email, 2 Jul 2026". */
    @Column(length = 200)
    private String motDueBasis;
    /** The advisories of the last MOT test. */
    @Column(length = 2000)
    private String motAdvisories;
    private LocalDate serviceDue;
    @Enumerated(EnumType.STRING)
    private DateSource serviceDueSource;
    /** Why the date is what it is, for example "DVLA email, 2 Jul 2026". */
    @Column(length = 200)
    private String serviceDueBasis;
    private Integer serviceDueKm;
    @Embedded
    private ServiceRecord lastService;
    private LocalDate roadTaxDue;
    @Enumerated(EnumType.STRING)
    private DateSource roadTaxDueSource;
    /** Why the date is what it is, for example "DVLA email, 2 Jul 2026". */
    @Column(length = 200)
    private String roadTaxDueBasis;
    /** The road tax for a year, in pounds. */
    @Column(precision = 10, scale = 2)
    private BigDecimal roadTaxYearly;
    private Boolean roadTaxDirectDebit;
    @Embedded
    private CarFinance finance;
    /** Set when the household no longer has the car. */
    private LocalDate soldOn;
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
    public Integer getYear() { return year; }
    public void setYear(Integer year) { this.year = year; }
    public String getColour() { return colour; }
    public void setColour(String colour) { this.colour = colour; }
    public String getFuel() { return fuel; }
    public void setFuel(String fuel) { this.fuel = fuel; }
    public LocalDate getMileageOn() { return mileageOn; }
    public void setMileageOn(LocalDate mileageOn) { this.mileageOn = mileageOn; }
    public String getMotDueBasis() { return motDueBasis; }
    public void setMotDueBasis(String motDueBasis) { this.motDueBasis = motDueBasis; }
    public DateSource getMotDueSource() { return motDueSource; }
    public void setMotDueSource(DateSource motDueSource) { this.motDueSource = motDueSource; }
    public String getMotAdvisories() { return motAdvisories; }
    public void setMotAdvisories(String motAdvisories) { this.motAdvisories = motAdvisories; }
    public String getServiceDueBasis() { return serviceDueBasis; }
    public void setServiceDueBasis(String serviceDueBasis) { this.serviceDueBasis = serviceDueBasis; }
    public DateSource getServiceDueSource() { return serviceDueSource; }
    public void setServiceDueSource(DateSource serviceDueSource) { this.serviceDueSource = serviceDueSource; }
    public ServiceRecord getLastService() { return lastService; }
    public void setLastService(ServiceRecord lastService) { this.lastService = lastService; }
    public String getRoadTaxDueBasis() { return roadTaxDueBasis; }
    public void setRoadTaxDueBasis(String roadTaxDueBasis) { this.roadTaxDueBasis = roadTaxDueBasis; }
    public DateSource getRoadTaxDueSource() { return roadTaxDueSource; }
    public void setRoadTaxDueSource(DateSource roadTaxDueSource) { this.roadTaxDueSource = roadTaxDueSource; }
    public BigDecimal getRoadTaxYearly() { return roadTaxYearly; }
    public void setRoadTaxYearly(BigDecimal roadTaxYearly) { this.roadTaxYearly = roadTaxYearly; }
    public Boolean getRoadTaxDirectDebit() { return roadTaxDirectDebit; }
    public void setRoadTaxDirectDebit(Boolean roadTaxDirectDebit) { this.roadTaxDirectDebit = roadTaxDirectDebit; }
    public CarFinance getFinance() { return finance; }
    public void setFinance(CarFinance finance) { this.finance = finance; }
    public LocalDate getSoldOn() { return soldOn; }
    public void setSoldOn(LocalDate soldOn) { this.soldOn = soldOn; }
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
