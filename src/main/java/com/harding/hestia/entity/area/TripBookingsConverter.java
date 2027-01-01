package com.harding.hestia.entity.area;

import com.fasterxml.jackson.core.type.TypeReference;
import jakarta.persistence.Converter;

import java.util.List;

/** A trip's bookings as JSON text. */
@Converter
public class TripBookingsConverter extends JsonListConverter<TripBooking> {

    public TripBookingsConverter() {
        super(new TypeReference<List<TripBooking>>() {
        });
    }
}
