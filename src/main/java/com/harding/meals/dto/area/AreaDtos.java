package com.harding.meals.dto.area;

import com.harding.meals.entity.area.*;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * The area dashboard shapes, shared by the REST API and the MCP tools.
 * See hestia/AREAS_CONTRACT.md. They stay here until the area API settles, then move to meals_model.
 */
public final class AreaDtos {

    private AreaDtos() {
    }

    public record Source(LastChange.Author by, String name, Instant at) {

        public static Source of(LastChange change) {
            return new Source(change.getBy(), change.getName(), change.getAt());
        }
    }

    public record VehicleInput(String name, String registration, String mainDriver, Integer mileageKm,
                               LocalDate motDue, LocalDate serviceDue, Integer serviceDueKm, LocalDate roadTaxDue,
                               String notes) {
    }

    /** insurancePolicyId and insuranceRenewal come from the CAR policy that names this vehicle, if one exists. */
    public record VehicleView(UUID id, String name, String registration, String mainDriver, Integer mileageKm,
                              LocalDate motDue, LocalDate serviceDue, Integer serviceDueKm, LocalDate roadTaxDue,
                              String notes, UUID insurancePolicyId, LocalDate insuranceRenewal, Source lastChange) {
    }

    public record PolicyInput(PolicyKind kind, String name, String provider, String policyNumber, UUID vehicleId,
                              String coverSummary, LocalDate renewalDate, BigDecimal premium,
                              PremiumFrequency premiumFrequency, String notes) {
    }

    public record PolicyView(UUID id, PolicyKind kind, String name, String provider, String policyNumber,
                             UUID vehicleId, String coverSummary, LocalDate renewalDate, BigDecimal premium,
                             PremiumFrequency premiumFrequency, String notes, Source lastChange) {
    }

    public record NewArea(String key, String name, AreaIcon icon, String purpose, List<Block> blocks) {
    }

    /** A null field keeps its current value. */
    public record AreaDetails(String name, AreaIcon icon, String purpose) {
    }

    public record CustomAreaView(String key, String name, AreaIcon icon, String purpose, List<Block> blocks,
                                 Source lastChange) {

        public static CustomAreaView of(CustomArea area) {
            return new CustomAreaView(area.getKey(), area.getName(), area.getIcon(), area.getPurpose(),
                    area.getBlocks(), Source.of(area.getLastChange()));
        }
    }

    public record CustomAreaSummary(String key, String name, AreaIcon icon) {

        public static CustomAreaSummary of(CustomArea area) {
            return new CustomAreaSummary(area.getKey(), area.getName(), area.getIcon());
        }
    }

    public record UpcomingDate(LocalDate date, String title, String area, String areaName) {
    }

    public record NotesText(String text) {
    }

    public record Done(boolean done) {
    }
}
