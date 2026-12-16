package com.harding.meals.service.area;

import com.harding.meals.dto.area.AreaDtos.PolicyInput;
import com.harding.meals.dto.area.AreaDtos.PolicyView;
import com.harding.meals.dto.area.AreaDtos.Source;
import com.harding.meals.entity.area.InsurancePolicy;
import com.harding.meals.entity.area.PolicyKind;
import com.harding.meals.entity.user.FamilyGroup;
import com.harding.meals.repository.InsurancePolicyRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static com.harding.meals.service.area.Fields.*;

/** The Insurance area: the household's policies. Members and the agent write through here. */
@Service
public class InsurancePolicyService {

    private static final Logger log = LoggerFactory.getLogger(InsurancePolicyService.class);

    private static final Comparator<InsurancePolicy> BY_RENEWAL = Comparator
            .comparing(InsurancePolicy::getRenewalDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(InsurancePolicy::getName);

    private final InsurancePolicyRepository policyRepository;
    private final VehicleService vehicleService;
    private final Households households;

    public InsurancePolicyService(InsurancePolicyRepository policyRepository, VehicleService vehicleService,
                                  Households households) {
        this.policyRepository = policyRepository;
        this.vehicleService = vehicleService;
        this.households = households;
    }

    /** By renewal date, the policies with no renewal date last. */
    @Transactional(readOnly = true)
    public List<PolicyView> list(UUID householdId) {
        return policyRepository.findAllByHousehold(households.get(householdId)).stream()
                .sorted(BY_RENEWAL)
                .map(InsurancePolicyService::view)
                .toList();
    }

    /** Creates a policy when id is null, else replaces every field of the policy. */
    @Transactional
    public PolicyView save(UUID householdId, UUID id, PolicyInput input, Actor actor) {
        FamilyGroup household = households.get(householdId);
        InsurancePolicy policy = id == null ? new InsurancePolicy(household) : find(household, id);
        apply(household, policy, required("policy", input));
        policy.setLastChange(actor.changeNow());
        InsurancePolicy saved = policyRepository.save(policy);
        if (actor.isAgent()) {
            log.info("Agent saved insurance policy {} in household {}", saved.getId(), householdId);
        }
        return view(saved);
    }

    @Transactional
    public void delete(UUID householdId, UUID id) {
        policyRepository.delete(find(households.get(householdId), id));
    }

    private InsurancePolicy find(FamilyGroup household, UUID id) {
        return policyRepository.findByIdAndHousehold(id, household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no insurance policy " + id + "."));
    }

    private void apply(FamilyGroup household, InsurancePolicy policy, PolicyInput input) {
        PolicyKind kind = required("kind", input.kind());
        if (input.vehicleId() != null && kind != PolicyKind.CAR) {
            throw new IllegalArgumentException("Only a CAR policy can name a vehicle.");
        }
        policy.setKind(kind);
        policy.setName(required("name", input.name()));
        policy.setProvider(optional("provider", input.provider()));
        policy.setPolicyNumber(optional("policyNumber", input.policyNumber()));
        policy.setVehicle(input.vehicleId() == null ? null : vehicleService.find(household, input.vehicleId()));
        policy.setCoverSummary(optional("coverSummary", input.coverSummary()));
        policy.setRenewalDate(input.renewalDate());
        policy.setPremium(notNegative("premium", input.premium()));
        policy.setPremiumFrequency(input.premiumFrequency());
        policy.setNotes(optionalLong("notes", input.notes()));
    }

    private static PolicyView view(InsurancePolicy policy) {
        return new PolicyView(policy.getId(), policy.getKind(), policy.getName(), policy.getProvider(),
                policy.getPolicyNumber(), policy.getVehicle() == null ? null : policy.getVehicle().getId(),
                policy.getCoverSummary(), policy.getRenewalDate(), policy.getPremium(), policy.getPremiumFrequency(),
                policy.getNotes(), Source.of(policy.getLastChange()));
    }
}
