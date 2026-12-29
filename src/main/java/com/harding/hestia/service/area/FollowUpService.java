package com.harding.hestia.service.area;

import com.harding.hestia.dto.review.ReviewDtos.FollowUpInput;
import com.harding.hestia.dto.review.ReviewDtos.FollowUpView;
import com.harding.hestia.entity.review.FollowUp;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.FollowUpRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Predicate;
import java.util.stream.Stream;

import static com.harding.hestia.service.area.Fields.orKept;
import static com.harding.hestia.service.area.Fields.optionalLong;
import static com.harding.hestia.service.area.Fields.required;
import static com.harding.hestia.service.area.Fields.requiredLong;

/** What Hestia comes back to for the household. The agent adds, looks and closes. A member can answer or end one. */
@Service
public class FollowUpService {

    public static final int MAX_OPEN = 10;
    /** A follow-up for a later day than this, like a yearly reminder, takes no room from the problems of now. */
    private static final int NEAR_DAYS = 90;
    /** A problem must reach a member in the end, not wait for ever. */
    static final int MAX_LOOKS = 3;
    private static final Duration CLOSED_SHOWN = Duration.ofDays(30);

    private final FollowUpRepository followUps;
    private final Households households;

    public FollowUpService(FollowUpRepository followUps, Households households) {
        this.followUps = followUps;
        this.households = households;
    }

    /** The open ones by the day to look again, then those closed in the last 30 days. */
    @Transactional(readOnly = true)
    public List<FollowUpView> list(UUID householdId) {
        return listWhere(households.get(householdId), followUp -> true);
    }

    /** The same, without those that are for another member. */
    @Transactional(readOnly = true)
    public List<FollowUpView> listFor(AppUser member) {
        return listWhere(member.getFamilyGroup(), followUp -> followUp.isFor(member));
    }

    private List<FollowUpView> listWhere(FamilyGroup household, Predicate<FollowUp> shown) {
        List<FollowUp> all = followUps.findAllByHouseholdOrderByLookOn(household).stream().filter(shown).toList();
        Instant shownFrom = Instant.now().minus(CLOSED_SHOWN);
        return Stream.concat(
                        all.stream().filter(FollowUp::isOpen),
                        all.stream().filter(followUp -> !followUp.isOpen() && followUp.getClosedAt().isAfter(shownFrom)))
                .map(FollowUpView::of)
                .toList();
    }

    /** Without an id: a new one, or the open one with the same topic for the same member. With an id: a look that gave no result. */
    @Transactional
    public FollowUpView save(UUID householdId, FollowUpInput input) {
        FamilyGroup household = households.get(householdId);
        if (input.id() != null) {
            return FollowUpView.of(lookedAgain(household, input));
        }
        String topic = Topics.required(input.topic());
        AppUser member = households.memberNamed(household, input.member());
        List<FollowUp> open = followUps.findAllByHouseholdOrderByLookOn(household).stream().filter(FollowUp::isOpen).toList();
        return FollowUpView.of(open.stream().filter(followUp -> followUp.getTopic().equals(topic))
                .filter(followUp -> Objects.equals(idOf(followUp.getMember()), idOf(member))).findFirst()
                .orElseGet(() -> add(household, member, topic, input, open)));
    }

    private static Long idOf(AppUser member) {
        return member == null ? null : member.getId();
    }

    private FollowUp add(FamilyGroup household, AppUser member, String topic, FollowUpInput input, List<FollowUp> open) {
        LocalDate lookOn = required("lookOn", input.lookOn());
        if (isNear(lookOn) && open.stream().filter(followUp -> isNear(followUp.getLookOn())).count() >= MAX_OPEN) {
            throw new IllegalArgumentException("%d follow-ups are open for the next months. Close one that matters less first.".formatted(MAX_OPEN));
        }
        return followUps.save(new FollowUp(household, member, topic, required("question", input.question()),
                requiredLong("basis", input.basis()), lookOn));
    }

    private static boolean isNear(LocalDate lookOn) {
        return lookOn.isBefore(LocalDate.now().plusDays(NEAR_DAYS));
    }

    private FollowUp lookedAgain(FamilyGroup household, FollowUpInput input) {
        FollowUp followUp = findOpen(household, input.id());
        if (followUp.getLooks() + 1 >= MAX_LOOKS) {
            throw new IllegalArgumentException(("You looked %d times with no result. Give it to a member now: ask with ask_member "
                    + "or add a todo, and then close it.").formatted(MAX_LOOKS));
        }
        LocalDate lookOn = required("lookOn", input.lookOn());
        followUp.lookedWithNoResult(orKept(optionalLong("basis", input.basis()), followUp.getBasis()), lookOn);
        return followUp;
    }

    /** nextLookOn: the day when the same thing comes back, or null when it does not. */
    @Transactional
    public FollowUpView close(UUID householdId, UUID id, String result, LocalDate nextLookOn) {
        if (nextLookOn != null && !nextLookOn.isAfter(LocalDate.now())) {
            throw new IllegalArgumentException("nextLookOn must be a day after today.");
        }
        FollowUp followUp = findOpen(households.get(householdId), id);
        followUp.close(FollowUp.Status.CLOSED, requiredLong("result", result), Actor.AGENT.name());
        if (nextLookOn != null) {
            followUps.save(followUp.nextOn(nextLookOn));
        }
        return FollowUpView.of(followUp);
    }

    /** A member knows the answer. The next review gets it. */
    @Transactional
    public FollowUpView answer(AppUser member, UUID id, String answer) {
        FollowUp followUp = findOpenFor(member, id);
        followUp.close(FollowUp.Status.ANSWERED, requiredLong("answer", answer), Households.nameOf(member));
        return FollowUpView.of(followUp);
    }

    @Transactional
    public FollowUpView end(AppUser member, UUID id) {
        FollowUp followUp = findOpenFor(member, id);
        followUp.close(FollowUp.Status.ENDED, null, Households.nameOf(member));
        return FollowUpView.of(followUp);
    }

    private FollowUp findOpenFor(AppUser member, UUID id) {
        return findOpen(member.getFamilyGroup(), id, followUp -> followUp.isFor(member));
    }

    private FollowUp findOpen(FamilyGroup household, UUID id) {
        return findOpen(household, id, followUp -> true);
    }

    private FollowUp findOpen(FamilyGroup household, UUID id, Predicate<FollowUp> visible) {
        return followUps.findByIdAndHousehold(id, household)
                .filter(FollowUp::isOpen)
                .filter(visible)
                .orElseThrow(() -> new ItemNotFoundException("The household has no open follow-up " + id + "."));
    }
}
