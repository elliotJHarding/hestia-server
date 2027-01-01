package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.BookingStatus;
import com.harding.hestia.dto.area.AreaDtos.CarStatuses;
import com.harding.hestia.dto.area.AreaDtos.StatusView;
import com.harding.hestia.dto.area.AreaDtos.StatusView.State;
import com.harding.hestia.dto.area.AreaDtos.StatusView.Tone;
import com.harding.hestia.dto.area.AreaDtos.TripStatuses;
import com.harding.hestia.entity.area.Bill;
import com.harding.hestia.entity.area.BillKind;
import com.harding.hestia.entity.area.BookingKind;
import com.harding.hestia.entity.area.BookingState;
import com.harding.hestia.entity.area.HouseItem;
import com.harding.hestia.entity.area.HouseItemKind;
import com.harding.hestia.entity.area.InsurancePolicy;
import com.harding.hestia.entity.area.PolicyStatus;
import com.harding.hestia.entity.area.Trip;
import com.harding.hestia.entity.area.TripBooking;
import com.harding.hestia.entity.area.Vehicle;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * The one rule for the state of a dated fact: a car's road tax, MOT and service, a policy's renewal, a house
 * item's due date and a bill's contract end.
 * Every screen and the agent show these states, and the todo rules start from them. Why one rule: when each
 * screen worked out a state itself, the same policy showed as fine on one screen and as a problem on another.
 */
public final class Statuses {

    /**
     * A date this near is due soon. A UK insurer sends the renewal price at least 21 days before, an MOT can
     * be done up to a month before it runs out with no loss of days, and the DVLA sends a tax reminder a month before.
     */
    public static final int SOON_DAYS = 30;

    /**
     * A new mortgage deal can be fixed about six months before the old one ends, and a tenancy renewal needs about
     * two months' notice. Other contracts need the usual 30 days.
     */
    static final int MORTGAGE_LEAD_DAYS = 180;
    static final int RENT_LEAD_DAYS = 60;

    /** Places to stay fill up and prices go up long before a trip, so what is still to book shows about half a year before. */
    static final int TRIP_LEAD_DAYS = 180;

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

    /** A CHECK is due at dueOn, and an APPLIANCE's warranty ends then. A CONTACT has no date. */
    public static StatusView ofHouseItem(HouseItem item, LocalDate today) {
        return ofDate(item.getKind() == HouseItemKind.CONTACT ? null : item.getDueOn(), today);
    }

    /** A failed payment comes first. Else the contract end, which is near as early as the bill's lead time. */
    public static StatusView ofBill(Bill bill, boolean unpaid, LocalDate today) {
        StatusView byDate = ofDate(bill.getContractEndsOn(), today, leadDays(bill.getKind()));
        return unpaid ? new StatusView(State.PAYMENT_FAILED, Tone.PROBLEM, byDate.date(), byDate.days()) : byDate;
    }

    /** What is sorted for a trip. Nothing matters any more once it is over. */
    public static TripStatuses ofTrip(Trip trip, LocalDate today) {
        return new TripStatuses(booking(trip, BookingKind.TRAVEL, today), booking(trip, BookingKind.STAY, today),
                booking(trip, BookingKind.CAR, today), booking(trip, BookingKind.ACTIVITY, today));
    }

    /** One thing that is still to book outweighs what is booked. */
    private static BookingStatus booking(Trip trip, BookingKind kind, LocalDate today) {
        Set<BookingState> states = trip.getBookings().stream()
                .filter(booking -> booking.kind() == kind)
                .map(TripBooking::state)
                .collect(Collectors.toSet());
        if (states.contains(BookingState.TO_BOOK)) {
            return new BookingStatus(BookingState.TO_BOOK, isComingUp(trip, today) ? Tone.SOON : Tone.UNKNOWN);
        }
        if (states.contains(BookingState.BOOKED)) {
            return new BookingStatus(BookingState.BOOKED, Tone.OK);
        }
        return states.isEmpty() ? new BookingStatus(null, Tone.UNKNOWN) : new BookingStatus(BookingState.NOT_NEEDED, Tone.OK);
    }

    private static boolean isComingUp(Trip trip, LocalDate today) {
        LocalDate lastDay = trip.getEndsOn() == null ? trip.getStartsOn() : trip.getEndsOn();
        return lastDay != null && !lastDay.isBefore(today) && !trip.getStartsOn().isAfter(today.plusDays(TRIP_LEAD_DAYS));
    }

    /** How long before its contract ends a bill needs a member. */
    static int leadDays(BillKind kind) {
        return switch (kind) {
            case MORTGAGE -> MORTGAGE_LEAD_DAYS;
            case RENT -> RENT_LEAD_DAYS;
            default -> SOON_DAYS;
        };
    }

    static StatusView ofDate(LocalDate date, LocalDate today) {
        return ofDate(date, today, SOON_DAYS);
    }

    static StatusView ofDate(LocalDate date, LocalDate today, int soonDays) {
        if (date == null) {
            return new StatusView(State.UNKNOWN, Tone.UNKNOWN, null, null);
        }
        int days = (int) ChronoUnit.DAYS.between(today, date);
        if (days < 0) {
            return new StatusView(State.OVERDUE, Tone.PROBLEM, date, days);
        }
        return days <= soonDays
                ? new StatusView(State.DUE_SOON, Tone.SOON, date, days)
                : new StatusView(State.OK, Tone.OK, date, days);
    }
}
