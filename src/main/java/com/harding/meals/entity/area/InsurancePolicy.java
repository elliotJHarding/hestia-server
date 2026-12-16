package com.harding.meals.entity.area;

import com.harding.meals.entity.user.FamilyGroup;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A household insurance policy, for the Insurance area. A CAR policy can name the vehicle it covers. */
@Entity
@Table(indexes = @Index(name = "idx_insurance_policy_household", columnList = "household_uuid"))
public class InsurancePolicy {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private PolicyKind kind;
    @Column(nullable = false)
    private String name;
    private String provider;
    private String policyNumber;
    @ManyToOne
    private Vehicle vehicle;
    private String coverSummary;
    private LocalDate renewalDate;
    /** In pounds. */
    @Column(precision = 10, scale = 2)
    private BigDecimal premium;
    @Enumerated(EnumType.STRING)
    private PremiumFrequency premiumFrequency;
    @Column(length = 2000)
    private String notes;

    @Embedded
    private LastChange lastChange;

    protected InsurancePolicy() {
    }

    public InsurancePolicy(FamilyGroup household) {
        this.household = household;
    }

    public UUID getId() { return id; }
    public FamilyGroup getHousehold() { return household; }
    public PolicyKind getKind() { return kind; }
    public void setKind(PolicyKind kind) { this.kind = kind; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getPolicyNumber() { return policyNumber; }
    public void setPolicyNumber(String policyNumber) { this.policyNumber = policyNumber; }
    public Vehicle getVehicle() { return vehicle; }
    public void setVehicle(Vehicle vehicle) { this.vehicle = vehicle; }
    public String getCoverSummary() { return coverSummary; }
    public void setCoverSummary(String coverSummary) { this.coverSummary = coverSummary; }
    public LocalDate getRenewalDate() { return renewalDate; }
    public void setRenewalDate(LocalDate renewalDate) { this.renewalDate = renewalDate; }
    public BigDecimal getPremium() { return premium; }
    public void setPremium(BigDecimal premium) { this.premium = premium; }
    public PremiumFrequency getPremiumFrequency() { return premiumFrequency; }
    public void setPremiumFrequency(PremiumFrequency premiumFrequency) { this.premiumFrequency = premiumFrequency; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public LastChange getLastChange() { return lastChange; }
    public void setLastChange(LastChange lastChange) { this.lastChange = lastChange; }
}
