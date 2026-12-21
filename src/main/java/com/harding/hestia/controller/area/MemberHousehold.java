package com.harding.hestia.controller.area;

import com.harding.hestia.entity.user.AppUser;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

import java.util.UUID;

/** Area data belongs to a household, so a member with no household has none. */
public final class MemberHousehold {

    private MemberHousehold() {
    }

    public static UUID of(AppUser member) {
        if (member.getFamilyGroup() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Join or create a household first");
        }
        return member.getFamilyGroup().getUuid();
    }
}
