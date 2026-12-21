package com.harding.hestia.entity.area;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;

import java.time.LocalDate;

/** The last service of a car. */
@Embeddable
public record ServiceRecord(
        @Column(name = "last_service_on") LocalDate on,
        @Column(name = "last_service_km") Integer mileageKm,
        @Column(name = "last_service_garage") String garage) {
}
