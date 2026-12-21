package com.harding.hestia.entity.area;

import com.harding.hestia.entity.user.FamilyGroup;
import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A household bill, for the Bills area: what it costs, how it is paid, and when its contract ends. */
@Entity
@Table(indexes = @Index(name = "idx_bill_household", columnList = "household_uuid"))
public class Bill {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "household_uuid")
    private FamilyGroup household;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private BillKind kind;
    @Column(nullable = false)
    private String name;
    private String provider;
    private String accountNumber;
    /** Each payment, in pounds. */
    @Column(precision = 10, scale = 2)
    private BigDecimal amount;
    @Enumerated(EnumType.STRING)
    private BillFrequency frequency;
    /** When it is not the frequency's: council tax is often 10 monthly payments. */
    private Integer paymentsPerYear;
    private Integer paymentDay;
    /** ANNUAL and QUARTERLY only: the month of the payment, or of the first quarter's. */
    private Integer paymentMonth;
    @Enumerated(EnumType.STRING)
    private PaymentMethod paymentMethod;
    /** A fixed rate end (mortgage), or a minimum term end (broadband). */
    private LocalDate contractEndsOn;
    @Enumerated(EnumType.STRING)
    private DateSource contractEndsOnSource;
    @Column(length = 200)
    private String contractEndsOnBasis;
    /** A price change that the provider announced, in pounds, from newAmountFrom. */
    @Column(precision = 10, scale = 2)
    private BigDecimal newAmount;
    private LocalDate newAmountFrom;
    @Column(length = 200)
    private String newAmountBasis;
    private String tariff;
    @Column(length = 2000)
    private String notes;

    @Embedded
    private LastChange lastChange;

    protected Bill() {
    }

    public Bill(FamilyGroup household) {
        this.household = household;
    }

    /**
     * The announced price is the price once its day comes. Why here: no job runs on that day, so the bill
     * moves on when it is next read or saved.
     */
    public void applyNewAmount(LocalDate today) {
        if (newAmount == null || newAmountFrom == null || newAmountFrom.isAfter(today)) {
            return;
        }
        amount = newAmount;
        newAmount = null;
        newAmountFrom = null;
        newAmountBasis = null;
    }

    public UUID getId() { return id; }
    public FamilyGroup getHousehold() { return household; }
    public BillKind getKind() { return kind; }
    public void setKind(BillKind kind) { this.kind = kind; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider; }
    public String getAccountNumber() { return accountNumber; }
    public void setAccountNumber(String accountNumber) { this.accountNumber = accountNumber; }
    public BigDecimal getAmount() { return amount; }
    public void setAmount(BigDecimal amount) { this.amount = amount; }
    public BillFrequency getFrequency() { return frequency; }
    public void setFrequency(BillFrequency frequency) { this.frequency = frequency; }
    public Integer getPaymentsPerYear() { return paymentsPerYear; }
    public void setPaymentsPerYear(Integer paymentsPerYear) { this.paymentsPerYear = paymentsPerYear; }
    public Integer getPaymentDay() { return paymentDay; }
    public void setPaymentDay(Integer paymentDay) { this.paymentDay = paymentDay; }
    public Integer getPaymentMonth() { return paymentMonth; }
    public void setPaymentMonth(Integer paymentMonth) { this.paymentMonth = paymentMonth; }
    public PaymentMethod getPaymentMethod() { return paymentMethod; }
    public void setPaymentMethod(PaymentMethod paymentMethod) { this.paymentMethod = paymentMethod; }
    public LocalDate getContractEndsOn() { return contractEndsOn; }
    public void setContractEndsOn(LocalDate contractEndsOn) { this.contractEndsOn = contractEndsOn; }
    public DateSource getContractEndsOnSource() { return contractEndsOnSource; }
    public void setContractEndsOnSource(DateSource source) { this.contractEndsOnSource = source; }
    public String getContractEndsOnBasis() { return contractEndsOnBasis; }
    public void setContractEndsOnBasis(String basis) { this.contractEndsOnBasis = basis; }
    public BigDecimal getNewAmount() { return newAmount; }
    public void setNewAmount(BigDecimal newAmount) { this.newAmount = newAmount; }
    public LocalDate getNewAmountFrom() { return newAmountFrom; }
    public void setNewAmountFrom(LocalDate newAmountFrom) { this.newAmountFrom = newAmountFrom; }
    public String getNewAmountBasis() { return newAmountBasis; }
    public void setNewAmountBasis(String newAmountBasis) { this.newAmountBasis = newAmountBasis; }
    public String getTariff() { return tariff; }
    public void setTariff(String tariff) { this.tariff = tariff; }
    public String getNotes() { return notes; }
    public void setNotes(String notes) { this.notes = notes; }
    public LastChange getLastChange() { return lastChange; }
    public void setLastChange(LastChange lastChange) { this.lastChange = lastChange; }
}
