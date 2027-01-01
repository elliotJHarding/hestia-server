package com.harding.hestia.dto.area;

import com.harding.hestia.entity.area.QuestionContent.QuickAnswer;
import com.harding.hestia.entity.area.*;
import com.harding.hestia.entity.user.AppUser;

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

    /**
     * A member's todo. kind defaults to OTHER. vehicleId, policyId, houseItemId, billId or tripId says what the
     * todo is about: at most one of them.
     */
    public record TodoInput(String title, String notes, TodoKind kind, LocalDate dueOn, BigDecimal amount,
                            UUID vehicleId, UUID policyId, UUID houseItemId, UUID billId, UUID tripId) {
    }

    /**
     * The agent's todo. sourceEmailId is the id of the email that shows the need: the same email cannot make
     * the same kind of todo twice, even after a member closed it.
     */
    public record AgentTodoInput(String title, String notes, TodoKind kind, LocalDate dueOn, BigDecimal amount,
                                 UUID vehicleId, UUID policyId, UUID houseItemId, UUID billId, UUID tripId,
                                 String sourceEmailId, String basis) {
    }

    /** prepared: what Hestia found or drafted for it. */
    public record TodoView(UUID id, String title, String notes, String prepared, TodoKind kind, LocalDate dueOn, BigDecimal amount,
                           UUID vehicleId, UUID policyId, UUID houseItemId, UUID billId, UUID tripId, TodoOrigin origin,
                           String basis, LocalDate createdOn, LocalDate closedOn, Todo.Closed closedBecause,
                           String closedBy, Source lastChange, Assignee assignee) {
    }

    /** The member who does a todo. */
    public record Assignee(Long id, String name) {

        public static Assignee of(AppUser member) {
            return member == null ? null : new Assignee(member.getId(), member.shortName());
        }
    }

    /** memberId is null for anyone. */
    public record AssigneeInput(Long memberId) {
    }

    /**
     * What a member asked the agent to change on a todo. A field that is left out stays. assignee is a member's
     * name, or "anyone".
     */
    public record AgentTodoChange(String title, String notes, LocalDate dueOn, BigDecimal amount, String assignee) {
    }

    public record MemberView(Long id, String name, boolean you) {

        public static MemberView of(AppUser member, AppUser caller) {
            return new MemberView(member.getId(), member.shortName(), member.getId().equals(caller.getId()));
        }
    }

    /**
     * The agent's question. A null kind is CHOICE. topic names what it settles. member is the name of the one member it is for, or null for
     * the household.
     */
    public record AgentQuestionInput(Question.Kind kind, String topic, String text, String evidence,
                                     String finding, List<String> facts, List<QuickAnswer> answers, String guess, String member) {
    }

    /** answer is one of the quick answers, or a member's own words. */
    public record AnswerInput(String answer) {
    }

    /** member is null when the question is for the household. decidedBy is the member who answered or ended it. */
    public record QuestionView(UUID id, Question.Kind kind, String topic, String text, String evidence,
                               String finding, List<String> facts, List<QuickAnswer> answers, String guess, String member, Question.Status status,
                               String answer, Instant askedAt, String decidedBy, Instant decidedAt) {
    }

    /** A member's PUT replaces every field. The agent's save keeps the fields it leaves out, and fills only empty ones. */
    public record HouseInput(String address, String postcode, String propertyType, Integer bedrooms,
                             Integer floorAreaM2, Tenure tenure, LocalDate since, String councilTaxBand, String council,
                             String energyRating, Integer energyScore, LocalDate energyValidUntil, String heating,
                             String stopcock, String fuseBox, String gasMeter, String electricityMeter,
                             String spareKey, String notes) {
    }

    /** pictureMadeAt is null when the house has no drawing. pictureSource says what it was drawn from. */
    public record HouseView(String address, String postcode, String propertyType, Integer bedrooms,
                            Integer floorAreaM2, Tenure tenure, LocalDate since, String councilTaxBand, String council,
                            String energyRating, Integer energyScore, LocalDate energyValidUntil, String heating,
                            String stopcock, String fuseBox, String gasMeter, String electricityMeter,
                            String spareKey, String notes, Instant pictureMadeAt, String pictureSource,
                            HouseLookView look, Source lastChange) {
    }

    /** How the house is dressed up today, like "Christmas". lastDay is null when a member must take it off. */
    public record HouseLookView(String name, LocalDate lastDay, Instant madeAt) {
    }

    /** dueOnSource and dueOnBasis work like a car date's source and basis. */
    public record HouseItemInput(HouseItemKind kind, String name, String detail, LocalDate lastDone, LocalDate dueOn,
                                 DateSource dueOnSource, String dueOnBasis, Integer everyMonths, String phone,
                                 BigDecimal cost, String notes) {
    }

    public record HouseItemView(UUID id, HouseItemKind kind, String name, String detail, LocalDate lastDone,
                                LocalDate dueOn, DateSource dueOnSource, String dueOnBasis, Integer everyMonths,
                                String phone, BigDecimal cost, String notes, StatusView state, Source lastChange) {
    }

    /** newAmount, newAmountFrom and newAmountBasis are a price change that the provider announced. */
    public record BillInput(BillKind kind, String name, String provider, String accountNumber, BigDecimal amount,
                            BillFrequency frequency, Integer paymentsPerYear, Integer paymentDay, Integer paymentMonth,
                            PaymentMethod paymentMethod, LocalDate contractEndsOn, DateSource contractEndsOnSource,
                            String contractEndsOnBasis, BigDecimal newAmount, LocalDate newAmountFrom,
                            String newAmountBasis, String tariff, String notes) {
    }

    /** yearlyCost is amount times the payments a year. */
    public record BillView(UUID id, BillKind kind, String name, String provider, String accountNumber,
                           BigDecimal amount, BillFrequency frequency, Integer paymentsPerYear, Integer paymentDay,
                           Integer paymentMonth, PaymentMethod paymentMethod, BigDecimal yearlyCost,
                           LocalDate contractEndsOn, DateSource contractEndsOnSource, String contractEndsOnBasis,
                           BigDecimal newAmount, LocalDate newAmountFrom, String newAmountBasis, String tariff,
                           String notes, StatusView state, Source lastChange) {
    }

    /**
     * datesSource and datesBasis work like a car date's source and basis, for both dates together. placeSource and
     * placeBasis do the same for the place.
     */
    public record TripInput(String name, LocalDate startsOn, LocalDate endsOn, DateSource datesSource,
                            String datesBasis, String place, DateSource placeSource, String placeBasis,
                            String address, String who, String notes, List<TripBooking> bookings) {
    }

    /** One part of a trip. state is null when nobody knows yet if it is booked. */
    public record BookingStatus(BookingState state, StatusView.Tone tone) {
    }

    public record TripStatuses(BookingStatus travel, BookingStatus stay, BookingStatus car, BookingStatus activities) {
    }

    /** By start date. pictureMadeAt is null when the trip has no drawing. It changes with each new drawing. */
    public record TripView(UUID id, String name, LocalDate startsOn, LocalDate endsOn, DateSource datesSource,
                           String datesBasis, String place, DateSource placeSource, String placeBasis,
                           String address, String who, String notes, List<TripBooking> bookings,
                           TripStatuses statuses, Instant pictureMadeAt, Source lastChange) {
    }

    /** A row shows the logo whose name its provider's name starts with. savedAt changes with each new logo. */
    public record LogoView(UUID id, String name, String domain, Instant savedAt) {
    }

    public record MeterReadingInput(LocalDate readOn, BigDecimal electricityKwh, BigDecimal gasM3, BigDecimal waterM3,
                                    Boolean supplierEstimate) {
    }

    public record MeterReadingView(UUID id, UUID billId, LocalDate readOn, BigDecimal electricityKwh,
                                   BigDecimal gasM3, BigDecimal waterM3, boolean supplierEstimate, String by) {

        public static MeterReadingView of(MeterReading reading) {
            return new MeterReadingView(reading.getId(), reading.getBill().getId(), reading.getReadOn(),
                    reading.getElectricityKwh(), reading.getGasM3(), reading.getWaterM3(),
                    reading.isSupplierEstimate(), reading.getBy());
        }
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

    /**
     * endsOn is the last day of something that takes longer than a day, like a trip, else null. estimated: the agent
     * worked the date out from a yearly cycle, so a member should check it.
     */
    public record UpcomingDate(LocalDate date, LocalDate endsOn, String title, String area, String areaName,
                               boolean estimated) {

        public UpcomingDate(LocalDate date, String title, String area, String areaName, boolean estimated) {
            this(date, null, title, area, areaName, estimated);
        }

        public UpcomingDate(LocalDate date, String title, String area, String areaName) {
            this(date, title, area, areaName, false);
        }
    }

    public record NotesText(String text) {
    }

    public record Done(boolean done) {
    }
}
