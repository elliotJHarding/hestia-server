package com.harding.hestia.entity.area;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

/**
 * One part of a trip: a flight, a lodge, a hire car, an activity.
 *
 * @param detail one line that a member needs on the day, like "Leaves Gatwick 09:20" or "Check in from 16:00"
 * @param price  in pounds
 * @param paid   null when it is not known
 * @param source where the booking came from. basis says it in words, like "Lakeside Lodges email, 2 Mar 2026"
 */
public record TripBooking(UUID id, BookingKind kind, BookingState state, String name, String provider,
                          String reference, String detail, LocalDate startsOn, LocalDate endsOn,
                          BigDecimal price, Boolean paid, DateSource source, String basis) {

    public TripBooking withSource(DateSource newSource, String newBasis) {
        return new TripBooking(id, kind, state, name, provider, reference, detail, startsOn, endsOn, price, paid,
                newSource, newBasis);
    }
}
