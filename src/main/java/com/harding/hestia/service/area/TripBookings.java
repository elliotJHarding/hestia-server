package com.harding.hestia.service.area;

import com.harding.hestia.entity.area.BookingState;
import com.harding.hestia.entity.area.DateSource;
import com.harding.hestia.entity.area.TripBooking;

import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static com.harding.hestia.service.area.Fields.*;

/** Decides a trip's bookings after a save. */
final class TripBookings {

    static final int MAX_BOOKINGS = 30;

    private TripBookings() {
    }

    /** A member gives the whole list. A booking that they left as it was keeps its source, and the others are theirs. */
    static List<TripBooking> fromMember(List<TripBooking> stored, List<TripBooking> given) {
        return atMost("bookings", given, MAX_BOOKINGS).stream()
                .map(TripBookings::checked)
                .map(booking -> stored.stream()
                        .filter(known -> known.withSource(null, null).equals(booking.withSource(null, null)))
                        .findFirst()
                        .orElse(booking.withSource(DateSource.MEMBER, null)))
                .toList();
    }

    /** The agent's bookings join the stored ones, or complete them. None goes, because the agent cannot delete. */
    static List<TripBooking> withAgents(List<TripBooking> stored, List<TripBooking> given) {
        List<TripBooking> bookings = new ArrayList<>(stored);
        for (TripBooking booking : atMost("bookings", given, MAX_BOOKINGS)) {
            int known = indexOf(booking, bookings);
            if (known < 0) {
                bookings.add(checked(booking.withSource(agentSource(booking), booking.basis())));
            } else {
                bookings.set(known, checked(merged(bookings.get(known), booking)));
            }
        }
        return atMost("bookings", bookings, MAX_BOOKINGS);
    }

    private static int indexOf(TripBooking booking, List<TripBooking> bookings) {
        if (booking.id() != null && bookings.stream().noneMatch(known -> known.id().equals(booking.id()))) {
            throw new ItemNotFoundException("The trip has no booking " + booking.id() + ".");
        }
        for (int i = 0; i < bookings.size(); i++) {
            TripBooking known = bookings.get(i);
            if (booking.id() != null ? known.id().equals(booking.id()) : isSameBooking(known, booking)) {
                return i;
            }
        }
        return -1;
    }

    /** One reference can cover the journey there and the journey back, so there the day tells them apart. */
    private static boolean isSameBooking(TripBooking known, TripBooking given) {
        if (known.kind() != given.kind()) {
            return false;
        }
        boolean sameDay = known.startsOn() != null && known.startsOn().equals(given.startsOn());
        if (sameReference(known.reference(), given.reference())) {
            return sameDay || sameName(known, given);
        }
        return (known.reference() == null || given.reference() == null) && sameName(known, given);
    }

    private static boolean sameName(TripBooking known, TripBooking given) {
        return given.name() != null && known.name().equalsIgnoreCase(given.name().strip());
    }

    /**
     * The agent's facts replace its own older facts. In a member's booking they fill only what is empty. One more
     * change is right there: an email can show that somebody booked what was still to book.
     */
    private static TripBooking merged(TripBooking known, TripBooking given) {
        boolean members = known.source() == DateSource.MEMBER;
        TripBooking first = members ? known : given;
        TripBooking second = members ? given : known;
        boolean nowBooked = known.state() == BookingState.TO_BOOK && given.state() == BookingState.BOOKED;
        return new TripBooking(known.id(), known.kind(),
                nowBooked ? BookingState.BOOKED : orKept(first.state(), second.state()),
                orKept(first.name(), second.name()),
                orKept(first.provider(), second.provider()),
                orKept(first.reference(), second.reference()),
                orKept(first.detail(), second.detail()),
                orKept(first.startsOn(), second.startsOn()),
                orKept(first.endsOn(), second.endsOn()),
                orKept(first.price(), second.price()),
                orKept(first.paid(), second.paid()),
                members ? DateSource.MEMBER : given.source() == null ? known.source() : agentSource(given),
                orKept(given.basis(), known.basis()));
    }

    private static DateSource agentSource(TripBooking booking) {
        return DateSources.after("booking", null, null, booking.name(), booking.source(), TripService.AGENT_SOURCES, Actor.AGENT);
    }

    private static TripBooking checked(TripBooking booking) {
        new Days(booking.startsOn(), booking.endsOn()).checked("booking ");
        return new TripBooking(
                booking.id() == null ? UUID.randomUUID() : booking.id(),
                required("booking kind", booking.kind()),
                required("booking state", booking.state()),
                required("booking name", booking.name()),
                optional("booking provider", booking.provider()),
                optional("booking reference", booking.reference()),
                optional("booking detail", booking.detail()),
                booking.startsOn(), booking.endsOn(),
                // One scale, so that 549 and 549.00 are the same price.
                booking.price() == null ? null : notNegative("booking price", booking.price()).setScale(2, RoundingMode.HALF_UP),
                booking.paid(), booking.source(), optional("booking basis", booking.basis()));
    }
}
