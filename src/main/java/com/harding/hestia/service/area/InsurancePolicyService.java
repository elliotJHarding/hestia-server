package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.PolicyInput;
import com.harding.hestia.dto.area.AreaDtos.PolicyView;
import com.harding.hestia.dto.area.AreaDtos.Source;
import com.harding.hestia.entity.area.BreakdownCover;
import com.harding.hestia.entity.area.InsurancePolicy;
import com.harding.hestia.entity.area.PolicyKind;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.InsurancePolicyRepository;
import com.harding.hestia.repository.TodoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.harding.hestia.service.area.Fields.*;

/** The Insurance area: the household's policies. Members and the agent write through here. */
@Service
public class InsurancePolicyService {

    /** The dates that the agent can empty by name. */
    public static final Set<String> CLEARABLE_DATES = Set.of("renewalDate");

    private static final Logger log = LoggerFactory.getLogger(InsurancePolicyService.class);

    private static final Comparator<InsurancePolicy> BY_RENEWAL = Comparator
            .comparing(InsurancePolicy::getRenewalDate, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(InsurancePolicy::getName);

    private final InsurancePolicyRepository policyRepository;
    private final TodoRepository todoRepository;
    private final VehicleService vehicleService;
    private final Households households;

    public InsurancePolicyService(InsurancePolicyRepository policyRepository, TodoRepository todoRepository,
                                  VehicleService vehicleService, Households households) {
        this.policyRepository = policyRepository;
        this.todoRepository = todoRepository;
        this.vehicleService = vehicleService;
        this.households = households;
    }

    /** By renewal date, the policies with no renewal date last. */
    @Transactional(readOnly = true)
    public List<PolicyView> list(UUID householdId) {
        FamilyGroup household = households.get(householdId);
        Set<UUID> unpaid = todoRepository.findUnpaidPolicyIds(household);
        LocalDate today = LocalDate.now();
        return policyRepository.findAllByHousehold(household).stream()
                .sorted(BY_RENEWAL)
                .map(policy -> view(policy, unpaid, today))
                .toList();
    }

    /**
     * With an id, replaces every field of the policy. With no id, creates a policy, except when the household has
     * one with the same policy number: then that policy changes, and the fields that input leaves out keep their
     * values. Why: a repeat discovery must not add a policy twice, or lose what a member wrote.
     */
    @Transactional
    public PolicyView save(UUID householdId, UUID id, PolicyInput input, Actor actor) {
        return save(householdId, id, input, Set.of(), actor);
    }

    /**
     * @param clear the dates to empty when input leaves them out, from {@link #CLEARABLE_DATES}. Why by name: the
     *              agent often sends null for a field that it does not use, so null cannot mean "empty this".
     */
    @Transactional
    public PolicyView save(UUID householdId, UUID id, PolicyInput input, Set<String> clear, Actor actor) {
        FamilyGroup household = households.get(householdId);
        PolicyInput given = required("policy", input);
        InsurancePolicy policy;
        if (id != null) {
            policy = find(household, id);
            apply(household, policy, given, actor);
        } else {
            Optional<InsurancePolicy> samePolicyNumber = withPolicyNumber(household, given.policyNumber());
            policy = samePolicyNumber.orElseGet(() -> new InsurancePolicy(household));
            apply(household, policy, samePolicyNumber.map(existing -> keepingWhatIsLeftOut(given, existing, clear)).orElse(given), actor);
        }
        policy.setLastChange(actor.changeNow());
        InsurancePolicy saved = policyRepository.save(policy);
        if (actor.isAgent()) {
            log.info("Agent saved insurance policy {} in household {}", saved.getId(), householdId);
        }
        return view(saved, todoRepository.findUnpaidPolicyIds(household), LocalDate.now());
    }

    @Transactional
    public void delete(UUID householdId, UUID id) {
        InsurancePolicy policy = find(households.get(householdId), id);
        todoRepository.deleteAllByPolicy(policy);
        policyRepository.delete(policy);
    }

    private Optional<InsurancePolicy> withPolicyNumber(FamilyGroup household, String policyNumber) {
        return policyRepository.findAllByHousehold(household).stream()
                .filter(policy -> sameReference(policy.getPolicyNumber(), policyNumber))
                .findFirst();
    }

    private static PolicyInput keepingWhatIsLeftOut(PolicyInput input, InsurancePolicy kept, Set<String> clear) {
        return new PolicyInput(
                orKept(input.kind(), kept.getKind()),
                orKept(input.name(), kept.getName()),
                orKept(input.provider(), kept.getProvider()),
                orKept(input.policyNumber(), kept.getPolicyNumber()),
                orKept(input.vehicleId(), kept.getVehicle() == null ? null : kept.getVehicle().getId()),
                orKept(input.coverSummary(), kept.getCoverSummary()),
                orKept("renewalDate", input.renewalDate(), kept.getRenewalDate(), clear),
                input.renewalDate() != null ? input.renewalDateSource() : kept.getRenewalDateSource(),
                input.renewalDate() != null ? input.renewalDateBasis() : kept.getRenewalDateBasis(),
                orKept(input.status(), kept.getStatus()),
                orKept(input.namedDrivers(), kept.getNamedDrivers()),
                orKept(input.premium(), kept.getPremium()),
                orKept(input.premiumFrequency(), kept.getPremiumFrequency()),
                orKept(input.renewalPremium(), kept.getRenewalPremium()),
                orKept(input.renewalPremiumFrequency(), kept.getRenewalPremiumFrequency()),
                orKept(input.helpPhone(), kept.getHelpPhone()),
                input.helpPhone() != null ? input.helpPhoneSource() : kept.getHelpPhoneSource(),
                input.helpPhone() != null ? input.helpPhoneBasis() : kept.getHelpPhoneBasis(),
                orKept(input.breakdownCover(), kept.getBreakdownCover()),
                orKept(input.notes(), kept.getNotes()));
    }

    private InsurancePolicy find(FamilyGroup household, UUID id) {
        return policyRepository.findByIdAndHousehold(id, household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no insurance policy " + id + "."));
    }

    private static final Set<PolicyKind> VEHICLE_KINDS = EnumSet.of(PolicyKind.CAR, PolicyKind.BREAKDOWN);

    private void apply(FamilyGroup household, InsurancePolicy policy, PolicyInput input, Actor actor) {
        PolicyKind kind = required("kind", input.kind());
        if (input.vehicleId() != null && !VEHICLE_KINDS.contains(kind)) {
            throw new IllegalArgumentException("Only a CAR or BREAKDOWN policy can name a vehicle.");
        }
        policy.setKind(kind);
        policy.setName(required("name", input.name()));
        policy.setProvider(optional("provider", input.provider()));
        policy.setPolicyNumber(optional("policyNumber", input.policyNumber()));
        policy.setVehicle(input.vehicleId() == null ? null : vehicleService.find(household, input.vehicleId()));
        policy.setCoverSummary(optional("coverSummary", input.coverSummary()));
        policy.setRenewalDateBasis(DateSources.basisAfter("renewalDate", policy.getRenewalDate(),
                policy.getRenewalDateBasis(), input.renewalDate(), input.renewalDateBasis(), actor));
        policy.setRenewalDateSource(DateSources.after("renewalDate", policy.getRenewalDate(),
                policy.getRenewalDateSource(), input.renewalDate(), input.renewalDateSource(), actor));
        policy.setRenewalDate(input.renewalDate());
        policy.setStatus(input.status());
        policy.setNamedDrivers(optional("namedDrivers", input.namedDrivers()));
        policy.setPremium(notNegative("premium", input.premium()));
        policy.setPremiumFrequency(input.premiumFrequency());
        policy.setRenewalPremium(notNegative("renewalPremium", input.renewalPremium()));
        policy.setRenewalPremiumFrequency(input.renewalPremium() == null ? null : input.renewalPremiumFrequency());
        String helpPhone = phone("helpPhone", input.helpPhone());
        policy.setHelpPhoneBasis(DateSources.basisAfter("helpPhone", policy.getHelpPhone(), policy.getHelpPhoneBasis(),
                helpPhone, input.helpPhoneBasis(), actor));
        policy.setHelpPhoneSource(DateSources.after("helpPhone", policy.getHelpPhone(), policy.getHelpPhoneSource(),
                helpPhone, input.helpPhoneSource(), actor));
        policy.setHelpPhone(helpPhone);
        BreakdownCover cover = input.breakdownCover();
        if (cover != null && kind != PolicyKind.BREAKDOWN) {
            throw new IllegalArgumentException("Only a BREAKDOWN policy has breakdownCover.");
        }
        policy.setBreakdownCover(cover == null || cover.equals(new BreakdownCover(null, null, null, null)) ? null : cover);
        policy.setNotes(optionalLong("notes", input.notes()));
    }

    private static PolicyView view(InsurancePolicy policy, Set<UUID> unpaid, LocalDate today) {
        return new PolicyView(policy.getId(), policy.getKind(), policy.getName(), policy.getProvider(),
                policy.getPolicyNumber(), policy.getVehicle() == null ? null : policy.getVehicle().getId(),
                policy.getCoverSummary(), policy.getRenewalDate(), policy.getRenewalDateSource(),
                policy.getRenewalDateBasis(), policy.getStatus(),
                Statuses.ofPolicy(policy, unpaid.contains(policy.getId()), today), policy.getNamedDrivers(),
                policy.getPremium(),
                policy.getPremiumFrequency(), policy.getRenewalPremium(), policy.getRenewalPremiumFrequency(),
                policy.getHelpPhone(), policy.getHelpPhoneSource(),
                policy.getHelpPhoneBasis(), policy.getBreakdownCover(), policy.getNotes(),
                Source.of(policy.getLastChange()));
    }
}
