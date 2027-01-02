package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.FactDtos.FactInput;
import com.harding.hestia.dto.area.FactDtos.FactView;
import com.harding.hestia.entity.area.HouseholdFact;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.HouseholdFactRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.stream.Stream;

import static com.harding.hestia.service.area.Fields.optional;
import static com.harding.hestia.service.area.Fields.required;

/** What forms ask and no area has a field for. Kept, so that nobody gives the same answer twice. */
@Service
public class HouseholdFactService {

    static final int MOST_FACTS = 200;
    private static final int LONGEST_ABOUT = 60;
    private static final int LONGEST_NAME = 80;

    private final HouseholdFactRepository facts;
    private final Households households;

    public HouseholdFactService(HouseholdFactRepository facts, Households households) {
        this.facts = facts;
        this.households = households;
    }

    /** reader: the member who asks, or null for a task of the server, which sees no private fact. */
    @Transactional(readOnly = true)
    public List<FactView> list(UUID householdId, AppUser reader) {
        return all(households.get(householdId))
                .filter(fact -> reader == null ? fact.getMember() == null : fact.isFor(reader))
                .map(FactView::of).toList();
    }

    /** owner: the one member who sees it, or null for the household. A refused fact saves nothing, and its caller can go on. */
    @Transactional(noRollbackFor = IllegalArgumentException.class)
    public FactView learn(UUID householdId, AppUser owner, FactInput input, boolean confirmed) {
        FamilyGroup household = households.get(householdId);
        String about = line("about", input.about(), LONGEST_ABOUT);
        String name = line("name", input.name(), LONGEST_NAME);
        String value = line("value", input.value(), Fields.TEXT_LENGTH);
        String source = line("source", input.source(), Fields.TEXT_LENGTH);
        SafeText.requireNoLink("A fact", Stream.of(about, name, value));
        SafeText.requireNoSecret("A fact", Stream.of(name, value));
        HouseholdFact fact = all(household)
                .filter(known -> Objects.equals(idOf(known.getMember()), idOf(owner)))
                .filter(known -> known.getAbout().equalsIgnoreCase(about) && known.getName().equalsIgnoreCase(name))
                .findFirst().orElseGet(() -> newFact(household, owner, about, name));
        fact.learn(value, source, confirmed, Instant.now());
        return FactView.of(facts.save(fact));
    }

    /** The member says that it is right, or corrects it. */
    @Transactional
    public FactView confirm(AppUser member, UUID id, String value) {
        HouseholdFact fact = find(member, id);
        String said = line("value", value, Fields.TEXT_LENGTH);
        SafeText.requireNoSecret("A fact", Stream.of(said));
        fact.learn(said, Households.nameOf(member) + " confirmed this", true, Instant.now());
        return FactView.of(fact);
    }

    @Transactional
    public void remove(AppUser member, UUID id) {
        facts.delete(find(member, id));
    }

    private HouseholdFact newFact(FamilyGroup household, AppUser owner, String about, String name) {
        if (all(household).count() >= MOST_FACTS) {
            throw new IllegalArgumentException("Hestia keeps %d facts already. A member can remove some in the app.".formatted(MOST_FACTS));
        }
        return new HouseholdFact(household, owner, about, name);
    }

    private Stream<HouseholdFact> all(FamilyGroup household) {
        return facts.findAllByHouseholdOrderByAboutAscNameAsc(household).stream();
    }

    private HouseholdFact find(AppUser member, UUID id) {
        return facts.findByIdAndHousehold(id, member.getFamilyGroup()).filter(fact -> fact.isFor(member))
                .orElseThrow(() -> new ItemNotFoundException("The household has no fact " + id + "."));
    }

    private static String line(String field, String value, int max) {
        return required(field, optional(field, value, max)).replaceAll("\\s+", " ");
    }

    private static Long idOf(AppUser member) {
        return member == null ? null : member.getId();
    }
}
