package com.harding.meals.service.area;

import com.harding.meals.dto.area.AreaDtos.CarStatuses;
import com.harding.meals.dto.area.AreaDtos.StatusView;
import com.harding.meals.dto.area.AreaDtos.StatusView.State;
import com.harding.meals.dto.area.AreaDtos.StatusView.Tone;
import com.harding.meals.entity.area.InsurancePolicy;
import com.harding.meals.entity.area.PolicyStatus;
import com.harding.meals.entity.area.Vehicle;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;

/**
 * The one rule for the state of a dated fact: a car's road tax, MOT and service, and a policy's renewal.
 * Every screen and the agent show these states, and the todo rules start from them. Why one rule: when each
 * screen worked out a state itself, the same policy showed as fine on one screen and as a problem on another.
 */
public final class Statuses {

    /**
     * A date this near is due soon. A UK insurer sends the renewal price at least 21 days before, an MOT can
     * be done up to a month before it runs out with no loss of days, and the DVLA sends a tax reminder a month before.
     */
    public static final int SOON_DAYS = 30;

    private Statuses() {
    }

    public static CarStatuses ofCar(Vehicle car, InsurancePolicy carPolicy, boolean carPolicyUnpaid, LocalDate today) {
        return new CarStatuses(roadTax(car, today), mot(car, today), service(car, today),
                carInsurance(carPolicy, carPolicyUnpaid, today));
    }

    /** Road tax paid by Direct Debit renews itself, so a near date is not something to do. */
    static StatusView roadTax(Vehicle car, LocalDate today) {
        StatusView status = ofDate(car.getRoadTaxDue(), today);
        return status.state() == State.DUE_SOON && Boolean.TRUE.equals(car.getRoadTaxDirectDebit())
                ? status.withTone(Tone.OK)
                : status;
    }

    static StatusView mot(Vehicle car, LocalDate today) {
        return ofDate(car.getMotDue(), today);
    }

    /** A service is due at a date or at a distance, whichever comes first. */
    static StatusView service(Vehicle car, LocalDate today) {
        StatusView byDate = ofDate(car.getServiceDue(), today);
        boolean pastDistance = car.getServiceDueKm() != null && car.getMileageKm() != null
                && car.getMileageKm() >= car.getServiceDueKm();
        return pastDistance && byDate.state() != State.OVERDUE
                ? new StatusView(State.OVERDUE, Tone.PROBLEM, byDate.date(), byDate.days())
                : byDate;
    }

    /**
     * A policy as the Insurance area shows it. A failed payment comes first, because the cover can end. An ended
     * policy is history, so it has no colour. A renewal that is near or past comes before "not confirmed".
     */
    public static StatusView ofPolicy(InsurancePolicy policy, boolean unpaid, LocalDate today) {
        StatusView byDate = ofDate(policy.getRenewalDate(), today);
        if (unpaid) {
            return new StatusView(State.PAYMENT_FAILED, Tone.PROBLEM, byDate.date(), byDate.days());
        }
        if (policy.getStatus() == PolicyStatus.ENDED) {
            return new StatusView(State.ENDED, Tone.UNKNOWN, byDate.date(), byDate.days());
        }
        if (byDate.state() == State.OVERDUE || byDate.state() == State.DUE_SOON) {
            return byDate;
        }
        if (policy.getStatus() == PolicyStatus.UNCONFIRMED) {
            return new StatusView(State.NOT_CONFIRMED, Tone.UNKNOWN, byDate.date(), byDate.days());
        }
        return byDate;
    }

    /** A car's insurance: as its CAR policy, except that an ended policy leaves the car with no cover. */
    static StatusView carInsurance(InsurancePolicy carPolicy, boolean unpaid, LocalDate today) {
        if (carPolicy == null) {
            return ofDate(null, today);
        }
        StatusView status = ofPolicy(carPolicy, unpaid, today);
        return status.state() == State.ENDED ? status.withTone(Tone.PROBLEM) : status;
    }

    static StatusView ofDate(LocalDate date, LocalDate today) {
        if (date == null) {
            return new StatusView(State.UNKNOWN, Tone.UNKNOWN, null, null);
        }
        int days = (int) ChronoUnit.DAYS.between(today, date);
        if (days < 0) {
            return new StatusView(State.OVERDUE, Tone.PROBLEM, date, days);
        }
        return days <= SOON_DAYS
                ? new StatusView(State.DUE_SOON, Tone.SOON, date, days)
                : new StatusView(State.OK, Tone.OK, date, days);
    }
}
