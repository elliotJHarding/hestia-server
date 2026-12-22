package com.harding.hestia.controller;

import com.harding.hestia.dto.area.AreaDtos.MemberView;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.AppUserRepository;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Comparator;
import java.util.List;

/** The people of the household, with the ids that a todo's assignee uses. */
@RestController
public class HouseholdMemberController {

    private final AppUserRepository users;

    public HouseholdMemberController(AppUserRepository users) {
        this.users = users;
    }

    /** The caller first. A member with no household is alone. */
    @GetMapping("/household/members")
    List<MemberView> members(@AuthenticationPrincipal AppUser caller) {
        List<AppUser> household = caller.getFamilyGroup() == null
                ? List.of(caller) : users.findAllByFamilyGroup(caller.getFamilyGroup());
        return household.stream()
                .sorted(Comparator.comparing((AppUser member) -> !member.getId().equals(caller.getId()))
                        .thenComparing(AppUser::getId))
                .map(member -> MemberView.of(member, caller))
                .toList();
    }
}
