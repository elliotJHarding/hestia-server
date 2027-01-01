package com.harding.hestia.entity.area;

public enum BookingState {
    BOOKED,
    /** Somebody still has to sort it out. */
    TO_BOOK,
    /** Nothing to book, for example when the household drives there or stays with friends. */
    NOT_NEEDED
}
