package com.harding.hestia.entity.area;

import com.harding.hestia.entity.user.FamilyGroup;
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
    @Enumerated(EnumType.STRING)
    private DateSource renewalDateSource;
    @Column(length = 200)
    private String renewalDateBasis;
    /** The number to call for help: the breakdown line, or the claims line. */
    @Column(length = 40)
    private String helpPhone;
    @Enumerated(EnumType.STRING)
    private DateSource helpPhoneSource;
    @Column(length = 200)
    private String helpPhoneBasis;
    @Embedded
    private BreakdownCover breakdownCover;
    @Enumerated(EnumType.STRING)
    private PolicyStatus status;
    /** The drivers that a CAR policy names, as the household writes them. */
    private String namedDrivers;
    /** In pounds. */
    @Column(precision = 10, scale = 2)
    private BigDecimal premium;
    @Enumerated(EnumType.STRING)
    private PremiumFrequency premiumFrequency;
    /** The price the insurer quoted for the next term, in pounds. It means nothing after the renewal date. */
    @Column(precision = 10, scale = 2)
    private BigDecimal renewalPremium;
    /** How often the quoted price is paid. Null: as often as the premium. */
    @Enumerated(EnumType.STRING)
    private PremiumFrequency renewalPremiumFrequency;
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
    public String getRenewalDateBasis() { return renewalDateBasis; }
    public void setRenewalDateBasis(String renewalDateBasis) { this.renewalDateBasis = renewalDateBasis; }
    public String getHelpPhone() { return helpPhone; }
    public void setHelpPhone(String helpPhone) { this.helpPhone = helpPhone; }
    public DateSource getHelpPhoneSource() { return helpPhoneSource; }
    public void setHelpPhoneSource(DateSource helpPhoneSource) { this.helpPhoneSource = helpPhoneSource; }
    public String getHelpPhoneBasis() { return helpPhoneBasis; }
    public void setHelpPhoneBasis(String helpPhoneBasis) { this.helpPhoneBasis = helpPhoneBasis; }
    public BreakdownCover getBreakdownCover() { return breakdownCover; }
    public void setBreakdownCover(BreakdownCover breakdownCover) { this.breakdownCover = breakdownCover; }
    public DateSource getRenewalDateSource() { return renewalDateSource; }
    public void setRenewalDateSource(DateSource renewalDateSource) { this.renewalDateSource = renewalDateSource; }
    public PolicyStatus getStatus() { return status; }
    public void setStatus(PolicyStatus status) { this.status = status; }
    public String getNamedDrivers() { return namedDrivers; }
    public void setNamedDrivers(String namedDrivers) { this.namedDrivers = namedDrivers; }
    public LocalDate getRenewalDate() { return renewalDate; }
    public void setRenewalDate(LocalDate renewalDate) { this.renewalDate = renewalDate; }
    public BigDecimal getPremium() { return premium; }
    public void setPremium(BigDecimal premium) { this.premium = premium; }
    public PremiumFrequency getPremiumFrequency() { return premiumFrequency; }
    public void setPremiumFrequency(PremiumFrequency premiumFrequency) { this.premiumFrequency = premiumFrequency; }
    public BigDecimal getRenewalPremium() { return renewalPremium; }
    public void setRenewalPremium(BigDecimal renewalPremium) { this.renewalPremium = renewalPremium; }
    public PremiumFrequency getRenewalPremiumFrequency() { return renewalPremiumFrequency; }
    public void setRenewalPremiumFrequency(PremiumFrequency frequency) { this.renewalPremiumFrequency = frequency; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public LastChange getLastChange() { return lastChange; }
    public void setLastChange(LastChange lastChange) { this.lastChange = lastChange; }
}
