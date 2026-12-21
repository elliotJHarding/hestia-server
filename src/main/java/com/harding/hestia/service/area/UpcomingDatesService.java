package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.UpcomingDate;
import com.harding.hestia.entity.area.Bill;
import com.harding.hestia.entity.area.Block;
import com.harding.hestia.entity.area.Block.*;
import com.harding.hestia.entity.area.CustomArea;
import com.harding.hestia.entity.area.InsurancePolicy;
import com.harding.hestia.entity.area.CarFinance;
import com.harding.hestia.entity.area.DateSource;
import com.harding.hestia.entity.area.HouseItem;
import com.harding.hestia.entity.area.Vehicle;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.BillRepository;
import com.harding.hestia.repository.CustomAreaRepository;
import com.harding.hestia.repository.HouseItemRepository;
import com.harding.hestia.repository.InsurancePolicyRepository;
import com.harding.hestia.repository.VehicleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * The dates that are coming up in every area: MOTs, renewals, house checks, bill contract ends and price changes,
 * and the dates in agent-made dashboards.
 */
@Service
public class UpcomingDatesService {

    public static final int MAX_DAYS = 366;

    private final VehicleRepository vehicleRepository;
    private final InsurancePolicyRepository policyRepository;
    private final HouseItemRepository houseItemRepository;
    private final BillRepository billRepository;
    private final CustomAreaRepository areaRepository;
    private final Households households;

    public UpcomingDatesService(VehicleRepository vehicleRepository, InsurancePolicyRepository policyRepository,
                                HouseItemRepository houseItemRepository, BillRepository billRepository,
                                CustomAreaRepository areaRepository, Households households) {
        this.vehicleRepository = vehicleRepository;
        this.policyRepository = policyRepository;
        this.houseItemRepository = houseItemRepository;
        this.billRepository = billRepository;
        this.areaRepository = areaRepository;
        this.households = households;
    }

    /** The dates in the given number of days from today, today included, by date. */
    @Transactional(readOnly = true)
    public List<UpcomingDate> upcoming(UUID householdId, int days, LocalDate today) {
        if (days < 1 || days > MAX_DAYS) {
            throw new IllegalArgumentException("days must be 1 to %d, not %d.".formatted(MAX_DAYS, days));
        }
        LocalDate last = today.plusDays(days - 1L);
        FamilyGroup household = households.get(householdId);
        return Stream.of(
                        vehicleRepository.findAllByHouseholdOrderByName(household).stream()
                                .filter(vehicle -> vehicle.getSoldOn() == null)
                                .flatMap(this::vehicleDates),
                        policyRepository.findAllByHousehold(household).stream().map(this::renewal),
                        houseItemRepository.findAllByHousehold(household).stream().map(UpcomingDatesService::houseItemDate),
                        billRepository.findAllByHousehold(household).stream().flatMap(UpcomingDatesService::billDates),
                        areaRepository.findAllByHouseholdOrderByName(household).stream().flatMap(this::areaDates))
                .flatMap(dates -> dates)
                .filter(date -> date.date() != null && !date.date().isBefore(today) && !date.date().isAfter(last))
                .sorted(Comparator.comparing(UpcomingDate::date).thenComparing(UpcomingDate::title))
                .toList();
    }

    private Stream<UpcomingDate> vehicleDates(Vehicle vehicle) {
        CarFinance finance = vehicle.getFinance();
        return Stream.of(
                cars(vehicle.getMotDue(), vehicle.getMotDueSource(), vehicle.getName() + " MOT"),
                cars(vehicle.getServiceDue(), vehicle.getServiceDueSource(), vehicle.getName() + " service"),
                cars(vehicle.getRoadTaxDue(), vehicle.getRoadTaxDueSource(), vehicle.getName() + " road tax"),
                cars(finance == null ? null : finance.endsOn(), null, vehicle.getName() + " finance ends"));
    }

    private static UpcomingDate cars(LocalDate date, DateSource source, String title) {
        return new UpcomingDate(date, title, "cars", "Cars", source == DateSource.ESTIMATED);
    }

    private UpcomingDate renewal(InsurancePolicy policy) {
        return new UpcomingDate(policy.getRenewalDate(), policy.getName() + " renewal", "insurance", "Insurance",
                policy.getRenewalDateSource() == DateSource.ESTIMATED);
    }

    /** A CHECK is due, and an APPLIANCE's warranty ends. A CONTACT has no date. */
    private static UpcomingDate houseItemDate(HouseItem item) {
        String title = switch (item.getKind()) {
            case CHECK -> item.getName();
            case APPLIANCE -> item.getName() + " warranty ends";
            case CONTACT -> null;
        };
        return new UpcomingDate(title == null ? null : item.getDueOn(), title, "house", "House",
                item.getDueOnSource() == DateSource.ESTIMATED);
    }

    private static Stream<UpcomingDate> billDates(Bill bill) {
        return Stream.of(
                new UpcomingDate(bill.getContractEndsOn(), bill.getName() + " contract ends", "bills", "Bills",
                        bill.getContractEndsOnSource() == DateSource.ESTIMATED),
                new UpcomingDate(bill.getNewAmountFrom(), bill.getName() + " price changes", "bills", "Bills"));
    }

    private Stream<UpcomingDate> areaDates(CustomArea area) {
        return area.getBlocks().stream()
                .flatMap(UpcomingDatesService::datesIn)
                .map(dated -> new UpcomingDate(dated.date(), dated.title(), area.getKey(), area.getName()));
    }

    private record Dated(LocalDate date, String title) {
    }

    /** List dates, the due dates of unticked checklist items, and the dates on cards. */
    private static Stream<Dated> datesIn(Block block) {
        return switch (block) {
            case ItemList list -> list.items().stream().map(item -> new Dated(item.date(), item.text()));
            case Checklist checklist -> checklist.items().stream()
                    .filter(item -> !item.done())
                    .map(item -> new Dated(item.due(), item.text()));
            case Cards cards -> cards.cards().stream().flatMap(card -> card.fields().stream()
                    .map(field -> new Dated(field.date(), card.title() + ": " + field.label())));
            case Figures figures -> Stream.empty();
            case Notes notes -> Stream.empty();
        };
    }
}
