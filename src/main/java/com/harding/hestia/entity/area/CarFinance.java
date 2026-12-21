package com.harding.hestia.entity.area;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

import java.math.BigDecimal;
import java.time.LocalDate;

/** How a car is paid for, when it is not owned outright. */
@Embeddable
public record CarFinance(
        @Enumerated(EnumType.STRING) @Column(name = "finance_kind") FinanceKind kind,
        @Column(name = "finance_lender") String lender,
        @Column(name = "finance_monthly_payment", precision = 10, scale = 2) BigDecimal monthlyPayment,
        @Column(name = "finance_ends_on") LocalDate endsOn,
        @Column(name = "finance_final_payment", precision = 10, scale = 2) BigDecimal finalPayment,
        @Column(name = "finance_km_per_year") Integer kmPerYear,
        @Column(name = "finance_starts_on") LocalDate startsOn,
        /** In pounds, for each kilometre over the yearly limit. */
        @Column(name = "finance_excess_per_km", precision = 10, scale = 2) BigDecimal excessPerKm) {
}
