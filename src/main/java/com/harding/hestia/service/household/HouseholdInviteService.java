package com.harding.hestia.service.household;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.entity.user.HouseholdInvite;
import com.harding.hestia.entity.user.PublicDetails;
import com.harding.hestia.repository.AppUserRepository;
import com.harding.hestia.repository.FamilyGroupRepository;
import com.harding.hestia.repository.HouseholdInviteRepository;
import com.harding.hestia.service.crypto.Secrets;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;

/** Invites people into a household, and opens new households. Each invite works once, for 7 days. */
@Service
public class HouseholdInviteService {

    private final HouseholdInviteRepository invites;
    private final FamilyGroupRepository households;
    private final AppUserRepository members;
    private final Operators operators;
    private final String webUrl;

    public HouseholdInviteService(HouseholdInviteRepository invites, FamilyGroupRepository households,
                                  AppUserRepository members, Operators operators,
                                  @Value("${hestia.web-url}") String webUrl) {
        this.invites = invites;
        this.households = households;
        this.members = members;
        this.operators = operators;
        this.webUrl = webUrl;
    }

    /** The only time that the link exists as text. */
    public record InviteLink(String link, Instant expiresAt) {
    }

    /** What the invited person sees before they sign in. */
    public record InvitePreview(String invitedBy, String invitedByPictureUrl, boolean opensHousehold) {
    }

    @Transactional
    public InviteLink invite(AppUser member) {
        if (member.getFamilyGroup() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Join a household before you invite someone.");
        }
        return issue(member.getFamilyGroup(), member, false);
    }

    @Transactional
    public InviteLink openHousehold(AppUser operator) {
        if (!operators.include(operator)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the people who run Hestia can open a household.");
        }
        FamilyGroup household = households.save(new FamilyGroup());
        return issue(household, operator, true);
    }

    @Transactional(readOnly = true)
    public InvitePreview preview(String code) {
        HouseholdInvite invite = invites.findByCodeHash(Secrets.hash(code))
                .filter(found -> found.isOpen(Instant.now()))
                .orElseThrow(HouseholdInviteService::notUsable);
        PublicDetails invitedBy = invite.getInvitedBy().getPublicDetails();
        return new InvitePreview(invitedBy.getName(), invitedBy.getPictureUrl(), invite.opensHousehold());
    }

    /** A repeat by a member who is in the household already changes nothing. */
    @Transactional
    public void accept(String code, AppUser caller) {
        HouseholdInvite invite = invites.lockByCodeHash(Secrets.hash(code)).orElseThrow(HouseholdInviteService::notUsable);
        AppUser member = members.findById(caller.getId()).orElseThrow();
        FamilyGroup current = member.getFamilyGroup();
        if (current != null && current.getUuid().equals(invite.getHousehold().getUuid())) {
            return;
        }
        if (current != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "You are already in another household.");
        }
        if (!invite.isOpen(Instant.now())) {
            throw notUsable();
        }
        invite.acceptedBy(member);
        member.setFamilyGroup(invite.getHousehold());
    }

    /** True from the acceptance of an invite until the member finishes the welcome steps. */
    @Transactional(readOnly = true)
    public boolean needsWelcome(AppUser member) {
        return !invites.findAllByAcceptedByAndWelcomedAtIsNull(member).isEmpty();
    }

    @Transactional
    public void welcomed(AppUser member) {
        invites.findAllByAcceptedByAndWelcomedAtIsNull(member).forEach(invite -> invite.welcomed(Instant.now()));
    }

    private InviteLink issue(FamilyGroup household, AppUser invitedBy, boolean opensHousehold) {
        String code = Secrets.random();
        HouseholdInvite invite = invites.save(
                new HouseholdInvite(household, invitedBy, opensHousehold, Secrets.hash(code), Instant.now()));
        return new InviteLink(webUrl + "/join/" + code, invite.getExpiresAt());
    }

    /** The same words for an unknown, a used and an old code, so that nobody can test codes. */
    private static ResponseStatusException notUsable() {
        return new ResponseStatusException(HttpStatus.NOT_FOUND, "This invite does not work any more. Ask for a new one.");
    }
}
