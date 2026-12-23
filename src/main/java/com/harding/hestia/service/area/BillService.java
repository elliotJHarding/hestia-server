package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.BillInput;
import com.harding.hestia.dto.area.AreaDtos.BillView;
import com.harding.hestia.dto.area.AreaDtos.MeterReadingInput;
import com.harding.hestia.dto.area.AreaDtos.MeterReadingView;
import com.harding.hestia.dto.area.AreaDtos.Source;
import com.harding.hestia.entity.area.Bill;
import com.harding.hestia.entity.area.BillFrequency;
import com.harding.hestia.entity.area.BillKind;
import com.harding.hestia.entity.area.MeterReading;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.BillRepository;
import com.harding.hestia.repository.MeterReadingRepository;
import com.harding.hestia.repository.TodoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.harding.hestia.service.area.Fields.*;

/** The Bills area: the household's bills and their meter readings. Members and the agent write through here. */
@Service
public class BillService {

    /** The dates that the agent can empty by name. */
    public static final Set<String> CLEARABLE_DATES = Set.of("contractEndsOn");

    private static final Logger log = LoggerFactory.getLogger(BillService.class);

    private static final Comparator<Bill> BY_KIND_THEN_NAME = Comparator
            .comparing(Bill::getKind)
            .thenComparing(Bill::getName, String.CASE_INSENSITIVE_ORDER);
    private static final Set<BillFrequency> WITH_PAYMENT_MONTH = EnumSet.of(BillFrequency.ANNUAL, BillFrequency.QUARTERLY);

    private final BillRepository billRepository;
    private final MeterReadingRepository readingRepository;
    private final TodoRepository todoRepository;
    private final Households households;

    public BillService(BillRepository billRepository, MeterReadingRepository readingRepository,
                       TodoRepository todoRepository, Households households) {
        this.billRepository = billRepository;
        this.readingRepository = readingRepository;
        this.todoRepository = todoRepository;
        this.households = households;
    }

    /** By kind, then name. A price change whose day has come is the price now. */
    @Transactional
    public List<BillView> list(UUID householdId) {
        FamilyGroup household = households.get(householdId);
        Set<UUID> unpaid = todoRepository.findUnpaidBillIds(household);
        LocalDate today = LocalDate.now();
        List<Bill> bills = billRepository.findAllByHousehold(household);
        bills.forEach(bill -> bill.applyNewAmount(today));
        return bills.stream()
                .sorted(BY_KIND_THEN_NAME)
                .map(bill -> view(bill, unpaid, today))
                .toList();
    }

    /**
     * With an id, replaces every field of the bill. With no id, creates a bill, except when the household has
     * one with the same account number: then that bill changes, and the fields that input leaves out keep their
     * values. Why: a repeat discovery must not add a bill twice, or lose what a member wrote.
     */
    @Transactional
    public BillView save(UUID householdId, UUID id, BillInput input, Actor actor) {
        return save(householdId, id, input, Set.of(), actor);
    }

    /**
     * @param clear the dates to empty when input leaves them out, from {@link #CLEARABLE_DATES}. Why by name: the
     *              agent often sends null for a field that it does not use, so null cannot mean "empty this".
     */
    @Transactional
    public BillView save(UUID householdId, UUID id, BillInput input, Set<String> clear, Actor actor) {
        FamilyGroup household = households.get(householdId);
        BillInput given = required("bill", input);
        Bill bill;
        if (id != null) {
            bill = find(household, id);
            apply(bill, given, actor);
        } else {
            Optional<Bill> sameAccount = withAccountNumber(household, given.accountNumber());
            bill = sameAccount.orElseGet(() -> new Bill(household));
            apply(bill, sameAccount.map(existing -> keepingWhatIsLeftOut(given, existing, clear)).orElse(given), actor);
        }
        LocalDate today = LocalDate.now();
        bill.applyNewAmount(today);
        bill.setLastChange(actor.changeNow());
        Bill saved = billRepository.save(bill);
        if (actor.isAgent()) {
            log.info("Agent saved bill {} in household {}", saved.getId(), householdId);
        }
        return view(saved, todoRepository.findUnpaidBillIds(household), today);
    }

    /** The bill's readings and todos go too. */
    @Transactional
    public void delete(UUID householdId, UUID id) {
        Bill bill = find(households.get(householdId), id);
        readingRepository.deleteAllByBill(bill);
        todoRepository.deleteAllByBill(bill);
        billRepository.delete(bill);
    }

    /** Newest first. */
    @Transactional(readOnly = true)
    public List<MeterReadingView> readings(UUID householdId, UUID billId) {
        Bill bill = find(households.get(householdId), billId);
        return readingRepository.findAllByBillOrderByReadOnDesc(bill).stream().map(MeterReadingView::of).toList();
    }

    /**
     * Adds a reading to an ENERGY or WATER bill. A member's reading is by the member. The agent's comes from the
     * supplier's email, so it is by the provider.
     */
    @Transactional
    public MeterReadingView addReading(UUID householdId, UUID billId, MeterReadingInput input, Actor actor) {
        Bill bill = find(households.get(householdId), billId);
        MeterReadingInput given = required("reading", input);
        boolean energy = bill.getKind() == BillKind.ENERGY;
        if (!energy && bill.getKind() != BillKind.WATER) {
            throw new IllegalArgumentException("Only an ENERGY or a WATER bill has meter readings.");
        }
        if (energy ? given.waterM3() != null : given.electricityKwh() != null || given.gasM3() != null) {
            throw new IllegalArgumentException(energy
                    ? "An ENERGY bill has electricityKwh and gasM3 readings, not waterM3."
                    : "A WATER bill has waterM3 readings only.");
        }
        if (given.electricityKwh() == null && given.gasM3() == null && given.waterM3() == null) {
            throw new IllegalArgumentException("Give at least one reading.");
        }
        String by = actor.isAgent() ? orKept(bill.getProvider(), actor.name()) : actor.name();
        MeterReading reading = readingRepository.save(new MeterReading(bill, required("readOn", given.readOn()),
                notNegative("electricityKwh", given.electricityKwh()), notNegative("gasM3", given.gasM3()),
                notNegative("waterM3", given.waterM3()), Boolean.TRUE.equals(given.supplierEstimate()), by));
        if (actor.isAgent()) {
            log.info("Agent added a meter reading to bill {} in household {}", billId, householdId);
        }
        return MeterReadingView.of(reading);
    }

    @Transactional
    public void deleteReading(UUID householdId, UUID billId, UUID readingId) {
        Bill bill = find(households.get(householdId), billId);
        readingRepository.delete(readingRepository.findByIdAndBill(readingId, bill)
                .orElseThrow(() -> new ItemNotFoundException("The bill has no reading " + readingId + ".")));
    }

    Bill find(FamilyGroup household, UUID id) {
        return billRepository.findByIdAndHousehold(id, household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no bill " + id + "."));
    }

    private Optional<Bill> withAccountNumber(FamilyGroup household, String accountNumber) {
        return billRepository.findAllByHousehold(household).stream()
                .filter(bill -> sameReference(bill.getAccountNumber(), accountNumber))
                .findFirst();
    }

    private static BillInput keepingWhatIsLeftOut(BillInput input, Bill kept, Set<String> clear) {
        return new BillInput(
                orKept(input.kind(), kept.getKind()),
                orKept(input.name(), kept.getName()),
                orKept(input.provider(), kept.getProvider()),
                orKept(input.accountNumber(), kept.getAccountNumber()),
                orKept(input.amount(), kept.getAmount()),
                orKept(input.frequency(), kept.getFrequency()),
                orKept(input.paymentsPerYear(), kept.getPaymentsPerYear()),
                orKept(input.paymentDay(), kept.getPaymentDay()),
                orKept(input.paymentMonth(), kept.getPaymentMonth()),
                orKept(input.paymentMethod(), kept.getPaymentMethod()),
                orKept("contractEndsOn", input.contractEndsOn(), kept.getContractEndsOn(), clear),
                input.contractEndsOn() != null ? input.contractEndsOnSource() : kept.getContractEndsOnSource(),
                input.contractEndsOn() != null ? input.contractEndsOnBasis() : kept.getContractEndsOnBasis(),
                orKept(input.newAmount(), kept.getNewAmount()),
                input.newAmount() != null ? input.newAmountFrom() : kept.getNewAmountFrom(),
                input.newAmount() != null ? input.newAmountBasis() : kept.getNewAmountBasis(),
                orKept(input.tariff(), kept.getTariff()),
                orKept(input.notes(), kept.getNotes()));
    }

    private static void apply(Bill bill, BillInput input, Actor actor) {
        BillFrequency frequency = input.frequency();
        if (input.paymentMonth() != null && !WITH_PAYMENT_MONTH.contains(frequency)) {
            throw new IllegalArgumentException("Only an ANNUAL or QUARTERLY bill has a paymentMonth.");
        }
        if (input.newAmount() != null && input.newAmountFrom() == null) {
            throw new IllegalArgumentException("newAmountFrom is required with newAmount.");
        }
        bill.setKind(required("kind", input.kind()));
        bill.setName(required("name", input.name()));
        bill.setProvider(optional("provider", input.provider()));
        bill.setAccountNumber(optional("accountNumber", input.accountNumber()));
        bill.setAmount(notNegative("amount", input.amount()));
        bill.setFrequency(frequency);
        bill.setPaymentsPerYear(between("paymentsPerYear", input.paymentsPerYear(), 1, 52));
        bill.setPaymentDay(between("paymentDay", input.paymentDay(), 1, 31));
        bill.setPaymentMonth(between("paymentMonth", input.paymentMonth(), 1, 12));
        bill.setPaymentMethod(input.paymentMethod());
        bill.setContractEndsOnBasis(DateSources.basisAfter("contractEndsOn", bill.getContractEndsOn(),
                bill.getContractEndsOnBasis(), input.contractEndsOn(), input.contractEndsOnBasis(), actor));
        bill.setContractEndsOnSource(DateSources.after("contractEndsOn", bill.getContractEndsOn(),
                bill.getContractEndsOnSource(), input.contractEndsOn(), input.contractEndsOnSource(), actor));
        bill.setContractEndsOn(input.contractEndsOn());
        bill.setNewAmount(notNegative("newAmount", input.newAmount()));
        bill.setNewAmountFrom(input.newAmount() == null ? null : input.newAmountFrom());
        bill.setNewAmountBasis(input.newAmount() == null ? null : optional("newAmountBasis", input.newAmountBasis()));
        bill.setTariff(optional("tariff", input.tariff()));
        bill.setNotes(optionalLong("notes", input.notes()));
    }

    /** Each payment times the payments a year. Null when either is not known. */
    static BigDecimal yearlyCostOf(Bill bill) {
        Integer payments = bill.getPaymentsPerYear() != null ? bill.getPaymentsPerYear()
                : bill.getFrequency() == null ? null : bill.getFrequency().paymentsPerYear();
        return bill.getAmount() == null || payments == null ? null : bill.getAmount().multiply(BigDecimal.valueOf(payments));
    }

    private static BillView view(Bill bill, Set<UUID> unpaid, LocalDate today) {
        return new BillView(bill.getId(), bill.getKind(), bill.getName(), bill.getProvider(), bill.getAccountNumber(),
                bill.getAmount(), bill.getFrequency(), bill.getPaymentsPerYear(), bill.getPaymentDay(),
                bill.getPaymentMonth(), bill.getPaymentMethod(), yearlyCostOf(bill), bill.getContractEndsOn(),
                bill.getContractEndsOnSource(), bill.getContractEndsOnBasis(), bill.getNewAmount(),
                bill.getNewAmountFrom(), bill.getNewAmountBasis(), bill.getTariff(), bill.getNotes(),
                Statuses.ofBill(bill, unpaid.contains(bill.getId()), today), Source.of(bill.getLastChange()));
    }
}
