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

    /**
     * Each *Source says where its date came from, and each *Basis says why the date is what it is, for example
     * "DVLA email, 2 Jul 2026" or "test booked 26 Jun 2026, plus one year". A member leaves the sources out: the
     * server sets them. A member's change to a date clears its basis.
     */
    public record VehicleInput(String name, String registration, String mainDriver,
                               Integer year, String colour, String fuel,
                               Integer mileageKm, LocalDate mileageOn,
                               LocalDate motDue, DateSource motDueSource, String motDueBasis, String motAdvisories,
                               LocalDate serviceDue, DateSource serviceDueSource, String serviceDueBasis,
                               Integer serviceDueKm, ServiceRecord lastService,
                               LocalDate roadTaxDue, DateSource roadTaxDueSource, String roadTaxDueBasis,
                               BigDecimal roadTaxYearly, Boolean roadTaxDirectDebit,
                               CarFinance finance, LocalDate soldOn, String notes) {
    }

    /**
     * The state of a dated fact, from the one status rule (Statuses). The app picks the words for each state.
     * days is from today to date: negative when the date is past. Null when there is no date.
     */
    public record StatusView(State state, Tone tone, LocalDate date, Integer days) {

        public enum State { OK, DUE_SOON, OVERDUE, UNKNOWN, PAYMENT_FAILED, ENDED, NOT_CONFIRMED }

        /** How much a member must look: OK has no colour, SOON is ember, PROBLEM is red, UNKNOWN is grey. */
        public enum Tone { OK, SOON, PROBLEM, UNKNOWN }

        public StatusView withTone(Tone other) {
            return new StatusView(state, other, date, days);
        }
    }

    /** insurance is the state of the CAR policy that names the car. */
    public record CarStatuses(StatusView roadTax, StatusView mot, StatusView service, StatusView insurance) {
    }

    /**
     * The car's policies are in the Insurance list, each with its vehicleId: the car view does not copy them.
     * pictureMadeAt is null when the car has no picture. It changes with each new picture.
     */
    public record VehicleView(UUID id, String name, String registration, String mainDriver,
                              Integer year, String colour, String fuel,
                              Integer mileageKm, LocalDate mileageOn,
                              LocalDate motDue, DateSource motDueSource, String motDueBasis, String motAdvisories,
                              LocalDate serviceDue, DateSource serviceDueSource, String serviceDueBasis,
                              Integer serviceDueKm, ServiceRecord lastService,
                              LocalDate roadTaxDue, DateSource roadTaxDueSource, String roadTaxDueBasis,
                              BigDecimal roadTaxYearly, Boolean roadTaxDirectDebit,
                              CarFinance finance, LocalDate soldOn, String notes, CarStatuses statuses,
                              Instant pictureMadeAt, Source lastChange) {
    }

    /**
     * helpPhoneSource and helpPhoneBasis work like a date's source and basis. renewalPremium is the insurer's
     * quote for the next term; renewalPremiumFrequency null means as often as the premium.
     */
    public record PolicyInput(PolicyKind kind, String name, String provider, String policyNumber, UUID vehicleId,
                              String coverSummary, LocalDate renewalDate, DateSource renewalDateSource,
                              String renewalDateBasis, PolicyStatus status, String namedDrivers, BigDecimal premium,
                              PremiumFrequency premiumFrequency, BigDecimal renewalPremium,
                              PremiumFrequency renewalPremiumFrequency, String helpPhone, DateSource helpPhoneSource,
                              String helpPhoneBasis, BreakdownCover breakdownCover, String notes) {
    }

    public record PolicyView(UUID id, PolicyKind kind, String name, String provider, String policyNumber,
                             UUID vehicleId, String coverSummary, LocalDate renewalDate, DateSource renewalDateSource,
                             String renewalDateBasis, PolicyStatus status, StatusView state,
                             String namedDrivers, BigDecimal premium,
                             PremiumFrequency premiumFrequency, BigDecimal renewalPremium,
                             PremiumFrequency renewalPremiumFrequency, String helpPhone, DateSource helpPhoneSource,
                             String helpPhoneBasis, BreakdownCover breakdownCover, String notes, Source lastChange) {
    }

    /** A member's todo. kind defaults to OTHER. vehicleId and policyId say what the todo is about. */
    public record TodoInput(String title, String notes, TodoKind kind, LocalDate dueOn, BigDecimal amount,
                            UUID vehicleId, UUID policyId) {
    }

    /**
     * The agent's todo. sourceEmailId is the id of the email that shows the need: the same email cannot make
     * the same kind of todo twice, even after a member closed it.
     */
    public record AgentTodoInput(String title, String notes, TodoKind kind, LocalDate dueOn, BigDecimal amount,
                                 UUID vehicleId, UUID policyId, String sourceEmailId, String basis) {
    }

    public record TodoView(UUID id, String title, String notes, TodoKind kind, LocalDate dueOn, BigDecimal amount,
                           UUID vehicleId, UUID policyId, TodoOrigin origin, String basis, LocalDate createdOn,
                           LocalDate closedOn, Todo.Closed closedBecause, String closedBy, Source lastChange) {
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

    /** estimated: the agent worked the date out from a yearly cycle, so a member should check it. */
    public record UpcomingDate(LocalDate date, String title, String area, String areaName, boolean estimated) {

        public UpcomingDate(LocalDate date, String title, String area, String areaName) {
            this(date, title, area, areaName, false);
        }
    }

    public record NotesText(String text) {
    }

    public record Done(boolean done) {
    }
}
