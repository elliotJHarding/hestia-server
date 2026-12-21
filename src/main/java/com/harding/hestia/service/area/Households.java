package com.harding.hestia.service.area;

import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.FamilyGroupRepository;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Finds the household that a member or an agent token belongs to. */
@Component
public class Households {

    private final FamilyGroupRepository householdRepository;

    public Households(FamilyGroupRepository householdRepository) {
        this.householdRepository = householdRepository;
    }

    public FamilyGroup get(UUID householdId) {
        return householdRepository.findById(householdId)
                .orElseThrow(() -> new IllegalStateException("Household %s does not exist".formatted(householdId)));
    }
}
