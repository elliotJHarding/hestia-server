package com.harding.hestia.service.area;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.AppUserRepository;
import com.harding.hestia.repository.FamilyGroupRepository;
import org.springframework.stereotype.Component;

import java.util.UUID;

/** Finds the household that a member or an agent token belongs to. */
@Component
public class Households {

    private final FamilyGroupRepository householdRepository;
    private final AppUserRepository memberRepository;

    public Households(FamilyGroupRepository householdRepository, AppUserRepository memberRepository) {
        this.householdRepository = householdRepository;
        this.memberRepository = memberRepository;
    }

    public FamilyGroup get(UUID householdId) {
        return householdRepository.findById(householdId)
                .orElseThrow(() -> new IllegalStateException("Household %s does not exist".formatted(householdId)));
    }

    /** The member with this name, or null for no name: then the thing is for the household. */
    AppUser memberNamed(FamilyGroup household, String name) {
        if (name == null || name.isBlank()) {
            return null;
        }
        return memberRepository.findAllByFamilyGroup(household).stream()
                .filter(member -> nameOf(member).equalsIgnoreCase(name.strip()))
                .findFirst()
                .orElseThrow(() -> new ItemNotFoundException("The household has no member named " + name + "."));
    }

    static String nameOf(AppUser member) {
        return Actor.member(member).name();
    }
}
