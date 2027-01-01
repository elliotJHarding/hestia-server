package com.harding.hestia.service.area;

import com.harding.hestia.entity.area.Trip;

import java.time.LocalDate;
import java.util.Objects;

/** From the first day to the last day. Either can be unknown. */
record Days(LocalDate from, LocalDate to) {

    static Days of(Trip trip) {
        return new Days(trip.getStartsOn(), trip.getEndsOn());
    }

    /** @param prefix what the dates are about, for the error, like "booking " */
    Days checked(String prefix) {
        if (to != null && from == null) {
            throw new IllegalArgumentException(prefix + "endsOn needs a startsOn.");
        }
        if (to != null && to.isBefore(from)) {
            throw new IllegalArgumentException(prefix + "endsOn cannot be before startsOn.");
        }
        return this;
    }

    Days orNull() {
        return from == null ? null : this;
    }

    /** True also when one of the two has no start: then nothing says that they are apart. */
    boolean overlap(Days other) {
        return from == null || other.from == null
                || !from.isAfter(Objects.requireNonNullElse(other.to, other.from))
                && !other.from.isAfter(Objects.requireNonNullElse(to, from));
    }
}
