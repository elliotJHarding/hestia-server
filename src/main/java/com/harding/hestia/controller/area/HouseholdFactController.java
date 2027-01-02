package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.FactDtos.FactView;
import com.harding.hestia.dto.preference.PreferenceDtos.TextInput;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.HouseholdFactService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** What Hestia found out for forms. Members confirm, correct and remove it. */
@RestController
@RequestMapping("/facts")
public class HouseholdFactController {

    private final HouseholdFactService facts;

    public HouseholdFactController(HouseholdFactService facts) {
        this.facts = facts;
    }

    @GetMapping
    List<FactView> list(@AuthenticationPrincipal AppUser member) {
        return facts.list(MemberHousehold.of(member), member);
    }

    @PutMapping("/{id}")
    FactView confirm(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody TextInput input) {
        MemberHousehold.of(member);
        return facts.confirm(member, id, input.text());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        MemberHousehold.of(member);
        facts.remove(member, id);
    }
}
