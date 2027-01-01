package com.harding.hestia.entity.area;

/** The parts of a trip that somebody can have to sort out. */
public enum BookingKind {
    /** Flights, trains, a ferry, or the drive there. */
    TRAVEL,
    STAY,
    /** A hire car, or parking. */
    CAR,
    /** What to do there, meals included. */
    ACTIVITY
}
