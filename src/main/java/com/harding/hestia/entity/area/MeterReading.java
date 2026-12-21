package com.harding.hestia.entity.area;

import jakarta.persistence.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/** A meter reading on an energy or water bill. */
@Entity
@Table(indexes = @Index(name = "idx_meter_reading_bill", columnList = "bill_id"))
public class MeterReading {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(optional = false)
    private Bill bill;

    @Column(nullable = false)
    private LocalDate readOn;
    @Column(precision = 12, scale = 3)
    private BigDecimal electricityKwh;
    @Column(precision = 12, scale = 3)
    private BigDecimal gasM3;
    @Column(precision = 12, scale = 3)
    private BigDecimal waterM3;
    /** The supplier estimated it. A member's reading is never an estimate. */
    private boolean supplierEstimate;
    /** A member's name, "Hestia", or the provider. */
    @Column(name = "read_by", nullable = false)
    private String by;

    protected MeterReading() {
    }

    public MeterReading(Bill bill, LocalDate readOn, BigDecimal electricityKwh, BigDecimal gasM3, BigDecimal waterM3,
                        boolean supplierEstimate, String by) {
        this.bill = bill;
        this.readOn = readOn;
        this.electricityKwh = electricityKwh;
        this.gasM3 = gasM3;
        this.waterM3 = waterM3;
        this.supplierEstimate = supplierEstimate;
        this.by = by;
    }

    public UUID getId() { return id; }
    public Bill getBill() { return bill; }
    public LocalDate getReadOn() { return readOn; }
    public BigDecimal getElectricityKwh() { return electricityKwh; }
    public BigDecimal getGasM3() { return gasM3; }
    public BigDecimal getWaterM3() { return waterM3; }
    public boolean isSupplierEstimate() { return supplierEstimate; }
    public String getBy() { return by; }
}
