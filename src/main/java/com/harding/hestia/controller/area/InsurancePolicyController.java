package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.PolicyInput;
import com.harding.hestia.dto.area.AreaDtos.PolicyView;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.InsurancePolicyService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** The Insurance area: the household's policies. */
@RestController
@RequestMapping("/insurance-policies")
public class InsurancePolicyController {

    private final InsurancePolicyService policies;

    public InsurancePolicyController(InsurancePolicyService policies) {
        this.policies = policies;
    }

    @GetMapping
    List<PolicyView> list(@AuthenticationPrincipal AppUser member) {
        return policies.list(MemberHousehold.of(member));
    }

    @PostMapping
    PolicyView add(@AuthenticationPrincipal AppUser member, @RequestBody PolicyInput policy) {
        return policies.save(MemberHousehold.of(member), null, policy, Actor.member(member));
    }

    @PutMapping("/{id}")
    PolicyView change(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody PolicyInput policy) {
        return policies.save(MemberHousehold.of(member), id, policy, Actor.member(member));
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        policies.delete(MemberHousehold.of(member), id);
    }
}
