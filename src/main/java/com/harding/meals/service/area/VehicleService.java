package com.harding.meals.service.area;

import com.harding.meals.dto.area.AreaDtos.Source;
import com.harding.meals.dto.area.AreaDtos.VehicleInput;
import com.harding.meals.dto.area.AreaDtos.VehicleView;
import com.harding.meals.entity.area.InsurancePolicy;
import com.harding.meals.entity.area.PolicyKind;
import com.harding.meals.entity.area.Vehicle;
import com.harding.meals.entity.user.FamilyGroup;
import com.harding.meals.repository.InsurancePolicyRepository;
import com.harding.meals.repository.VehicleRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static com.harding.meals.service.area.Fields.*;

/** The Cars area: the household's vehicles. Members and the agent write through here. */
@Service
public class VehicleService {

    private static final Logger log = LoggerFactory.getLogger(VehicleService.class);

    private final VehicleRepository vehicleRepository;
    private final InsurancePolicyRepository policyRepository;
    private final Households households;

    public VehicleService(VehicleRepository vehicleRepository, InsurancePolicyRepository policyRepository,
                          Households households) {
        this.vehicleRepository = vehicleRepository;
        this.policyRepository = policyRepository;
        this.households = households;
    }

    @Transactional(readOnly = true)
    public List<VehicleView> list(UUID householdId) {
        FamilyGroup household = households.get(householdId);
        List<InsurancePolicy> policies = policyRepository.findAllByHousehold(household);
        return vehicleRepository.findAllByHouseholdOrderByName(household).stream()
                .map(vehicle -> view(vehicle, policies))
                .toList();
    }

    /** Creates a vehicle when id is null, else replaces every field of the vehicle. */
    @Transactional
    public VehicleView save(UUID householdId, UUID id, VehicleInput input, Actor actor) {
        FamilyGroup household = households.get(householdId);
        Vehicle vehicle = id == null ? new Vehicle(household) : find(household, id);
        apply(vehicle, required("vehicle", input));
        vehicle.setLastChange(actor.changeNow());
        Vehicle saved = vehicleRepository.save(vehicle);
        if (actor.isAgent()) {
            log.info("Agent saved vehicle {} in household {}", saved.getId(), householdId);
        }
        return view(saved, policyRepository.findAllByVehicle(saved));
    }

    /** A CAR policy that names the vehicle keeps its other fields and names no vehicle. */
    @Transactional
    public void delete(UUID householdId, UUID id) {
        Vehicle vehicle = find(households.get(householdId), id);
        policyRepository.findAllByVehicle(vehicle).forEach(policy -> policy.setVehicle(null));
        vehicleRepository.delete(vehicle);
    }

    Vehicle find(FamilyGroup household, UUID id) {
        return vehicleRepository.findByIdAndHousehold(id, household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no vehicle " + id + "."));
    }

    private static void apply(Vehicle vehicle, VehicleInput input) {
        vehicle.setName(required("name", input.name()));
        vehicle.setRegistration(optional("registration", input.registration()));
        vehicle.setMainDriver(optional("mainDriver", input.mainDriver()));
        vehicle.setMileageKm(notNegative("mileageKm", input.mileageKm()));
        vehicle.setMotDue(input.motDue());
        vehicle.setServiceDue(input.serviceDue());
        vehicle.setServiceDueKm(notNegative("serviceDueKm", input.serviceDueKm()));
        vehicle.setRoadTaxDue(input.roadTaxDue());
        vehicle.setNotes(optionalLong("notes", input.notes()));
    }

    private static VehicleView view(Vehicle vehicle, Collection<InsurancePolicy> policies) {
        Optional<InsurancePolicy> insurance = policies.stream()
                .filter(policy -> policy.getKind() == PolicyKind.CAR)
                .filter(policy -> policy.getVehicle() != null && policy.getVehicle().getId().equals(vehicle.getId()))
                .findFirst();
        return new VehicleView(vehicle.getId(), vehicle.getName(), vehicle.getRegistration(), vehicle.getMainDriver(),
                vehicle.getMileageKm(), vehicle.getMotDue(), vehicle.getServiceDue(), vehicle.getServiceDueKm(),
                vehicle.getRoadTaxDue(), vehicle.getNotes(),
                insurance.map(InsurancePolicy::getId).orElse(null),
                insurance.map(InsurancePolicy::getRenewalDate).orElse(null),
                Source.of(vehicle.getLastChange()));
    }
}
