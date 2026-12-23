package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.Source;
import com.harding.hestia.dto.area.AreaDtos.VehicleInput;
import com.harding.hestia.dto.area.AreaDtos.VehicleView;
import com.harding.hestia.entity.area.CarFinance;
import com.harding.hestia.entity.area.InsurancePolicy;
import com.harding.hestia.entity.area.PolicyKind;
import com.harding.hestia.entity.area.ServiceRecord;
import com.harding.hestia.entity.area.Vehicle;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.InsurancePolicyRepository;
import com.harding.hestia.repository.TodoRepository;
import com.harding.hestia.repository.VehiclePictureRepository;
import com.harding.hestia.repository.VehiclePictureRepository.PictureStamp;
import com.harding.hestia.repository.VehicleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import static com.harding.hestia.service.area.Fields.*;

/** The Cars area: the household's vehicles. Members and the agent write through here. */
@Service
public class VehicleService {

    /** The dates that the agent can empty by name. */
    public static final Set<String> CLEARABLE_DATES = Set.of("motDue", "serviceDue", "roadTaxDue");

    private static final Logger log = LoggerFactory.getLogger(VehicleService.class);

    private final VehicleRepository vehicleRepository;
    private final InsurancePolicyRepository policyRepository;
    private final VehiclePictureRepository pictureRepository;
    private final TodoRepository todoRepository;
    private final Households households;

    public VehicleService(VehicleRepository vehicleRepository, InsurancePolicyRepository policyRepository,
                          VehiclePictureRepository pictureRepository, TodoRepository todoRepository,
                          Households households) {
        this.vehicleRepository = vehicleRepository;
        this.policyRepository = policyRepository;
        this.pictureRepository = pictureRepository;
        this.todoRepository = todoRepository;
        this.households = households;
    }

    @Transactional(readOnly = true)
    public List<VehicleView> list(UUID householdId) {
        FamilyGroup household = households.get(householdId);
        List<InsurancePolicy> policies = policyRepository.findAllByHousehold(household);
        Set<UUID> unpaid = todoRepository.findUnpaidPolicyIds(household);
        Map<UUID, Instant> pictures = picturesOf(household);
        LocalDate today = LocalDate.now();
        return vehicleRepository.findAllByHouseholdOrderByName(household).stream()
                .map(vehicle -> view(vehicle, policies, unpaid, pictures.get(vehicle.getId()), today))
                .toList();
    }

    /**
     * With an id, replaces every field of the vehicle. With no id, creates a vehicle, except when the household has
     * one with the same registration: then that vehicle changes, and the fields that input leaves out keep their
     * values. Why: a repeat discovery must not add a car twice, or lose what a member wrote.
     */
    @Transactional
    public VehicleView save(UUID householdId, UUID id, VehicleInput input, Actor actor) {
        return save(householdId, id, input, Set.of(), actor);
    }

    /**
     * @param clear the dates to empty when input leaves them out, from {@link #CLEARABLE_DATES}. Why by name: the
     *              agent often sends null for a field that it does not use, so null cannot mean "empty this".
     */
    @Transactional
    public VehicleView save(UUID householdId, UUID id, VehicleInput input, Set<String> clear, Actor actor) {
        FamilyGroup household = households.get(householdId);
        VehicleInput given = required("vehicle", input);
        Vehicle vehicle;
        if (id != null) {
            vehicle = find(household, id);
            apply(vehicle, given, actor);
        } else {
            Optional<Vehicle> sameRegistration = withRegistration(household, given.registration());
            vehicle = sameRegistration.orElseGet(() -> new Vehicle(household));
            apply(vehicle, sameRegistration.map(existing -> keepingWhatIsLeftOut(given, existing, clear)).orElse(given), actor);
        }
        vehicle.setLastChange(actor.changeNow());
        Vehicle saved = vehicleRepository.save(vehicle);
        if (actor.isAgent()) {
            log.info("Agent saved vehicle {} in household {}", saved.getId(), householdId);
        }
        return viewOf(saved);
    }

    @Transactional(readOnly = true)
    public VehicleView get(UUID householdId, UUID id) {
        return viewOf(find(households.get(householdId), id));
    }

    VehicleView viewOf(Vehicle vehicle) {
        return view(vehicle, policyRepository.findAllByVehicle(vehicle),
                todoRepository.findUnpaidPolicyIds(vehicle.getHousehold()),
                picturesOf(vehicle.getHousehold()).get(vehicle.getId()), LocalDate.now());
    }

    private Map<UUID, Instant> picturesOf(FamilyGroup household) {
        return pictureRepository.findStampsByHousehold(household).stream()
                .collect(Collectors.toMap(PictureStamp::getVehicleId, PictureStamp::getMadeAt));
    }

    /** A CAR policy that names the vehicle keeps its other fields and names no vehicle. The car's todos go. */
    @Transactional
    public void delete(UUID householdId, UUID id) {
        Vehicle vehicle = find(households.get(householdId), id);
        policyRepository.findAllByVehicle(vehicle).forEach(policy -> policy.setVehicle(null));
        todoRepository.deleteAllByVehicle(vehicle);
        vehicleRepository.delete(vehicle);
    }

    private Optional<Vehicle> withRegistration(FamilyGroup household, String registration) {
        return vehicleRepository.findAllByHouseholdOrderByName(household).stream()
                .filter(vehicle -> sameReference(vehicle.getRegistration(), registration))
                .findFirst();
    }

    private static VehicleInput keepingWhatIsLeftOut(VehicleInput input, Vehicle kept, Set<String> clear) {
        return new VehicleInput(
                orKept(input.name(), kept.getName()),
                orKept(input.registration(), kept.getRegistration()),
                orKept(input.mainDriver(), kept.getMainDriver()),
                orKept(input.year(), kept.getYear()),
                orKept(input.colour(), kept.getColour()),
                orKept(input.fuel(), kept.getFuel()),
                orKept(input.mileageKm(), kept.getMileageKm()),
                orKept(input.mileageOn(), kept.getMileageOn()),
                orKept("motDue", input.motDue(), kept.getMotDue(), clear),
                input.motDue() != null ? input.motDueSource() : kept.getMotDueSource(),
                input.motDue() != null ? input.motDueBasis() : kept.getMotDueBasis(),
                orKept(input.motAdvisories(), kept.getMotAdvisories()),
                orKept("serviceDue", input.serviceDue(), kept.getServiceDue(), clear),
                input.serviceDue() != null ? input.serviceDueSource() : kept.getServiceDueSource(),
                input.serviceDue() != null ? input.serviceDueBasis() : kept.getServiceDueBasis(),
                orKept(input.serviceDueKm(), kept.getServiceDueKm()),
                orKept(input.lastService(), kept.getLastService()),
                orKept("roadTaxDue", input.roadTaxDue(), kept.getRoadTaxDue(), clear),
                input.roadTaxDue() != null ? input.roadTaxDueSource() : kept.getRoadTaxDueSource(),
                input.roadTaxDue() != null ? input.roadTaxDueBasis() : kept.getRoadTaxDueBasis(),
                orKept(input.roadTaxYearly(), kept.getRoadTaxYearly()),
                orKept(input.roadTaxDirectDebit(), kept.getRoadTaxDirectDebit()),
                orKept(input.finance(), kept.getFinance()),
                orKept(input.soldOn(), kept.getSoldOn()),
                orKept(input.notes(), kept.getNotes()));
    }

    Vehicle find(FamilyGroup household, UUID id) {
        return vehicleRepository.findByIdAndHousehold(id, household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no vehicle " + id + "."));
    }

    private static void apply(Vehicle vehicle, VehicleInput input, Actor actor) {
        vehicle.setName(required("name", input.name()));
        vehicle.setRegistration(optional("registration", input.registration()));
        vehicle.setMainDriver(optional("mainDriver", input.mainDriver()));
        vehicle.setYear(yearOf(input.year()));
        vehicle.setColour(optional("colour", input.colour()));
        vehicle.setFuel(optional("fuel", input.fuel()));
        vehicle.setMileageKm(notNegative("mileageKm", input.mileageKm()));
        vehicle.setMileageOn(input.mileageOn());
        vehicle.setMotDueBasis(DateSources.basisAfter("motDue", vehicle.getMotDue(), vehicle.getMotDueBasis(),
                input.motDue(), input.motDueBasis(), actor));
        vehicle.setMotDueSource(DateSources.after("motDue", vehicle.getMotDue(), vehicle.getMotDueSource(),
                input.motDue(), input.motDueSource(), actor));
        vehicle.setMotDue(input.motDue());
        vehicle.setMotAdvisories(optionalLong("motAdvisories", input.motAdvisories()));
        vehicle.setServiceDueBasis(DateSources.basisAfter("serviceDue", vehicle.getServiceDue(), vehicle.getServiceDueBasis(),
                input.serviceDue(), input.serviceDueBasis(), actor));
        vehicle.setServiceDueSource(DateSources.after("serviceDue", vehicle.getServiceDue(),
                vehicle.getServiceDueSource(), input.serviceDue(), input.serviceDueSource(), actor));
        vehicle.setServiceDue(input.serviceDue());
        vehicle.setServiceDueKm(notNegative("serviceDueKm", input.serviceDueKm()));
        vehicle.setLastService(checked(input.lastService()));
        vehicle.setRoadTaxDueBasis(DateSources.basisAfter("roadTaxDue", vehicle.getRoadTaxDue(), vehicle.getRoadTaxDueBasis(),
                input.roadTaxDue(), input.roadTaxDueBasis(), actor));
        vehicle.setRoadTaxDueSource(DateSources.after("roadTaxDue", vehicle.getRoadTaxDue(),
                vehicle.getRoadTaxDueSource(), input.roadTaxDue(), input.roadTaxDueSource(), actor));
        vehicle.setRoadTaxDue(input.roadTaxDue());
        vehicle.setRoadTaxYearly(notNegative("roadTaxYearly", input.roadTaxYearly()));
        vehicle.setRoadTaxDirectDebit(input.roadTaxDirectDebit());
        vehicle.setFinance(checked(input.finance()));
        vehicle.setSoldOn(input.soldOn());
        vehicle.setNotes(optionalLong("notes", input.notes()));
    }

    private static Integer yearOf(Integer year) {
        if (year != null && (year < 1900 || year > 2100)) {
            throw new IllegalArgumentException("year must be from 1900 to 2100, not " + year + ".");
        }
        return year;
    }

    private static ServiceRecord checked(ServiceRecord service) {
        if (service == null || (service.on() == null && service.mileageKm() == null && service.garage() == null)) {
            return null;
        }
        return new ServiceRecord(service.on(), notNegative("lastService.mileageKm", service.mileageKm()),
                optional("lastService.garage", service.garage()));
    }

    private static CarFinance checked(CarFinance finance) {
        if (finance == null || finance.kind() == null && finance.lender() == null && finance.monthlyPayment() == null
                && finance.endsOn() == null && finance.finalPayment() == null && finance.kmPerYear() == null
                && finance.startsOn() == null && finance.excessPerKm() == null) {
            return null;
        }
        return new CarFinance(finance.kind(), optional("finance.lender", finance.lender()),
                notNegative("finance.monthlyPayment", finance.monthlyPayment()), finance.endsOn(),
                notNegative("finance.finalPayment", finance.finalPayment()),
                notNegative("finance.kmPerYear", finance.kmPerYear()), finance.startsOn(),
                notNegative("finance.excessPerKm", finance.excessPerKm()));
    }

    private static VehicleView view(Vehicle vehicle, Collection<InsurancePolicy> policies, Set<UUID> unpaid,
                                    Instant pictureMadeAt, LocalDate today) {
        InsurancePolicy insurance = policies.stream()
                .filter(policy -> policy.getKind() == PolicyKind.CAR)
                .filter(policy -> policy.getVehicle() != null && policy.getVehicle().getId().equals(vehicle.getId()))
                .findFirst().orElse(null);
        boolean insuranceUnpaid = insurance != null && unpaid.contains(insurance.getId());
        return new VehicleView(vehicle.getId(), vehicle.getName(), vehicle.getRegistration(), vehicle.getMainDriver(),
                vehicle.getYear(), vehicle.getColour(), vehicle.getFuel(),
                vehicle.getMileageKm(), vehicle.getMileageOn(),
                vehicle.getMotDue(), vehicle.getMotDueSource(), vehicle.getMotDueBasis(), vehicle.getMotAdvisories(),
                vehicle.getServiceDue(), vehicle.getServiceDueSource(), vehicle.getServiceDueBasis(),
                vehicle.getServiceDueKm(), vehicle.getLastService(),
                vehicle.getRoadTaxDue(), vehicle.getRoadTaxDueSource(), vehicle.getRoadTaxDueBasis(),
                vehicle.getRoadTaxYearly(), vehicle.getRoadTaxDirectDebit(),
                vehicle.getFinance(), vehicle.getSoldOn(),
                vehicle.getNotes(),
                Statuses.ofCar(vehicle, insurance, insuranceUnpaid, today),
                pictureMadeAt, Source.of(vehicle.getLastChange()));
    }
}
