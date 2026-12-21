package com.harding.hestia.util;

import com.harding.hestia.dto.area.AreaDtos.VehicleInput;
import com.harding.hestia.entity.area.DateSource;

import java.time.LocalDate;

/** A vehicle input with only the fields that a test names. The others are left out (null). */
public class VehicleInputBuilder {

    private String name;
    private String registration;
    private Integer year;
    private String colour;
    private LocalDate motDue;
    private DateSource motDueSource;

    public VehicleInputBuilder name(String name) {
        this.name = name;
        return this;
    }

    public VehicleInputBuilder registration(String registration) {
        this.registration = registration;
        return this;
    }

    public VehicleInputBuilder looks(int year, String colour) {
        this.year = year;
        this.colour = colour;
        return this;
    }

    public VehicleInputBuilder motDue(LocalDate motDue) {
        this.motDue = motDue;
        return this;
    }

    public VehicleInputBuilder motDue(LocalDate motDue, DateSource source) {
        this.motDue = motDue;
        this.motDueSource = source;
        return this;
    }

    public VehicleInput build() {
        return new VehicleInput(name, registration, null, year, colour, null, null, null,
                motDue, motDueSource, null, null, null, null, null, null, null, null, null, null, null, null,
                null, null, null);
    }
}
