package com.harding.hestia.entity.area;

/** How often a bill is paid. */
public enum BillFrequency {
    MONTHLY(12), QUARTERLY(4), ANNUAL(1);

    private final int paymentsPerYear;

    BillFrequency(int paymentsPerYear) {
        this.paymentsPerYear = paymentsPerYear;
    }

    public int paymentsPerYear() {
        return paymentsPerYear;
    }
}
