package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.HouseItemInput;
import com.harding.hestia.dto.area.AreaDtos.HouseItemView;
import com.harding.hestia.dto.area.AreaDtos.Source;
import com.harding.hestia.entity.area.HouseItem;
import com.harding.hestia.entity.area.HouseItemKind;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.HouseItemRepository;
import com.harding.hestia.repository.TodoRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.harding.hestia.service.area.Fields.*;

/** The House area's items: safety checks that repeat, appliances and tradespeople. */
@Service
public class HouseItemService {

    /** The dates that the agent can empty by name. */
    public static final Set<String> CLEARABLE_DATES = Set.of("dueOn");

    private static final Logger log = LoggerFactory.getLogger(HouseItemService.class);

    private static final Comparator<HouseItem> BY_KIND_THEN_DUE = Comparator
            .comparing(HouseItem::getKind)
            .thenComparing(HouseItem::getDueOn, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(HouseItem::getName, String.CASE_INSENSITIVE_ORDER);

    private final HouseItemRepository itemRepository;
    private final TodoRepository todoRepository;
    private final Households households;

    public HouseItemService(HouseItemRepository itemRepository, TodoRepository todoRepository, Households households) {
        this.itemRepository = itemRepository;
        this.todoRepository = todoRepository;
        this.households = households;
    }

    /** By kind, then due date with the undated last, then name. */
    @Transactional(readOnly = true)
    public List<HouseItemView> list(UUID householdId) {
        LocalDate today = LocalDate.now();
        return itemRepository.findAllByHousehold(households.get(householdId)).stream()
                .sorted(BY_KIND_THEN_DUE)
                .map(item -> view(item, today))
                .toList();
    }

    /**
     * With an id, replaces every field of the item. With no id, creates an item, except when the household has
     * one of the same kind and name: then that item changes, and the fields that input leaves out keep their
     * values. Why: a repeat discovery must not add the boiler service twice, or lose what a member wrote.
     */
    @Transactional
    public HouseItemView save(UUID householdId, UUID id, HouseItemInput input, Actor actor) {
        return save(householdId, id, input, Set.of(), actor);
    }

    /**
     * @param clear the dates to empty when input leaves them out, from {@link #CLEARABLE_DATES}. Why by name: the
     *              agent often sends null for a field that it does not use, so null cannot mean "empty this".
     */
    @Transactional
    public HouseItemView save(UUID householdId, UUID id, HouseItemInput input, Set<String> clear, Actor actor) {
        FamilyGroup household = households.get(householdId);
        HouseItemInput given = withDueOnWorkedOut(required("house item", input), actor);
        HouseItem item;
        if (id != null) {
            item = find(household, id);
            apply(item, given, actor);
        } else {
            Optional<HouseItem> sameName = withKindAndName(household, given.kind(), given.name());
            item = sameName.orElseGet(() -> new HouseItem(household));
            apply(item, sameName.map(existing -> keepingWhatIsLeftOut(given, existing, clear)).orElse(given), actor);
        }
        item.setLastChange(actor.changeNow());
        HouseItem saved = itemRepository.save(item);
        if (actor.isAgent()) {
            log.info("Agent saved house item {} in household {}", saved.getId(), householdId);
        }
        return view(saved, LocalDate.now());
    }

    /** The item's todos go too. */
    @Transactional
    public void delete(UUID householdId, UUID id) {
        HouseItem item = find(households.get(householdId), id);
        todoRepository.deleteAllByHouseItem(item);
        itemRepository.delete(item);
    }

    HouseItem find(FamilyGroup household, UUID id) {
        return itemRepository.findByIdAndHousehold(id, household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no house item " + id + "."));
    }

    /** Case and spaces do not count: "Boiler service" is "boiler  Service". */
    private Optional<HouseItem> withKindAndName(FamilyGroup household, HouseItemKind kind, String name) {
        return itemRepository.findAllByHousehold(household).stream()
                .filter(item -> item.getKind() == kind && sameReference(item.getName(), name))
                .findFirst();
    }

    private static HouseItemInput keepingWhatIsLeftOut(HouseItemInput input, HouseItem kept, Set<String> clear) {
        return new HouseItemInput(
                orKept(input.kind(), kept.getKind()),
                orKept(input.name(), kept.getName()),
                orKept(input.detail(), kept.getDetail()),
                orKept(input.lastDone(), kept.getLastDone()),
                orKept("dueOn", input.dueOn(), kept.getDueOn(), clear),
                input.dueOn() != null ? input.dueOnSource() : kept.getDueOnSource(),
                input.dueOn() != null ? input.dueOnBasis() : kept.getDueOnBasis(),
                orKept(input.everyMonths(), kept.getEveryMonths()),
                orKept(input.phone(), kept.getPhone()),
                orKept(input.cost(), kept.getCost()),
                orKept(input.notes(), kept.getNotes()));
    }

    private static void apply(HouseItem item, HouseItemInput input, Actor actor) {
        HouseItemKind kind = required("kind", input.kind());
        if (input.everyMonths() != null && kind != HouseItemKind.CHECK) {
            throw new IllegalArgumentException("Only a CHECK repeats: leave out everyMonths.");
        }
        if (input.phone() != null && kind != HouseItemKind.CONTACT) {
            throw new IllegalArgumentException("Only a CONTACT has a phone.");
        }
        if (input.dueOn() != null && kind == HouseItemKind.CONTACT) {
            throw new IllegalArgumentException("A CONTACT has no dueOn.");
        }
        item.setKind(kind);
        item.setName(required("name", input.name()));
        item.setDetail(optional("detail", input.detail()));
        item.setLastDone(input.lastDone());
        item.setEveryMonths(between("everyMonths", input.everyMonths(), 1, 240));
        item.setDueOnBasis(DateSources.basisAfter("dueOn", item.getDueOn(), item.getDueOnBasis(),
                input.dueOn(), input.dueOnBasis(), actor));
        item.setDueOnSource(DateSources.after("dueOn", item.getDueOn(), item.getDueOnSource(),
                input.dueOn(), input.dueOnSource(), actor));
        item.setDueOn(input.dueOn());
        item.setPhone(phone("phone", input.phone()));
        item.setCost(notNegative("cost", input.cost()));
        item.setNotes(optionalLong("notes", input.notes()));
    }

    /**
     * A member who gives when a check was last done and how often it repeats, and no due date, gets one.
     * Why before the save: a new lastDone must not keep the due date of the last one.
     */
    private static HouseItemInput withDueOnWorkedOut(HouseItemInput input, Actor actor) {
        if (actor.isAgent() || input.kind() != HouseItemKind.CHECK || input.dueOn() != null
                || input.lastDone() == null || input.everyMonths() == null) {
            return input;
        }
        LocalDate dueOn = input.lastDone().plusMonths(between("everyMonths", input.everyMonths(), 1, 240));
        return new HouseItemInput(input.kind(), input.name(), input.detail(), input.lastDone(), dueOn, null, null,
                input.everyMonths(), input.phone(), input.cost(), input.notes());
    }

    private static HouseItemView view(HouseItem item, LocalDate today) {
        return new HouseItemView(item.getId(), item.getKind(), item.getName(), item.getDetail(), item.getLastDone(),
                item.getDueOn(), item.getDueOnSource(), item.getDueOnBasis(), item.getEveryMonths(), item.getPhone(),
                item.getCost(), item.getNotes(), Statuses.ofHouseItem(item, today), Source.of(item.getLastChange()));
    }
}
