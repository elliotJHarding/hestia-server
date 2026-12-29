package com.harding.hestia.controller.area;

import com.harding.hestia.dto.preference.PreferenceDtos.PreferenceView;
import com.harding.hestia.dto.preference.PreferenceDtos.TextInput;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.PreferenceService;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.UUID;

/** What Hestia knows about how the members like things. One that is for another member does not exist here. */
@RestController
@RequestMapping("/preferences")
public class PreferenceController {

    private final PreferenceService preferences;

    public PreferenceController(PreferenceService preferences) {
        this.preferences = preferences;
    }

    @GetMapping
    List<PreferenceView> list(@AuthenticationPrincipal AppUser member) {
        MemberHousehold.of(member);
        return preferences.listFor(member);
    }

    @PostMapping("/{id}/accept")
    PreferenceView accept(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        MemberHousehold.of(member);
        return preferences.accept(member, id);
    }

    @PutMapping("/{id}")
    PreferenceView correct(@AuthenticationPrincipal AppUser member, @PathVariable UUID id, @RequestBody TextInput input) {
        MemberHousehold.of(member);
        return preferences.correct(member, id, input.text());
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void remove(@AuthenticationPrincipal AppUser member, @PathVariable UUID id) {
        MemberHousehold.of(member);
        preferences.remove(member, id);
    }
}
