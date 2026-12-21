package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.AreaDetails;
import com.harding.hestia.dto.area.AreaDtos.CustomAreaSummary;
import com.harding.hestia.dto.area.AreaDtos.CustomAreaView;
import com.harding.hestia.dto.area.AreaDtos.NewArea;
import com.harding.hestia.entity.area.Block;
import com.harding.hestia.entity.area.Block.*;
import com.harding.hestia.entity.area.CustomArea;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.CustomAreaRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.UnaryOperator;
import java.util.regex.Pattern;

import static com.harding.hestia.service.area.Fields.*;

/**
 * Areas that the agent makes. The agent designs each dashboard from blocks. Members can delete an area,
 * edit a notes block and tick checklist items.
 */
@Service
public class CustomAreaService {

    /** The built-in areas. School is not built yet, but keeps its key. */
    public static final Set<String> FIRST_CLASS_KEYS = Set.of("calendar", "meals", "cars", "insurance", "house", "bills", "school");

    static final int MAX_BLOCKS = 12;
    static final int MAX_ITEMS = 50;
    static final int MAX_CARD_FIELDS = 12;

    private static final Logger log = LoggerFactory.getLogger(CustomAreaService.class);
    private static final Pattern KEY = Pattern.compile("[a-z0-9]+(-[a-z0-9]+)*");

    private final CustomAreaRepository areaRepository;
    private final Households households;

    public CustomAreaService(CustomAreaRepository areaRepository, Households households) {
        this.areaRepository = areaRepository;
        this.households = households;
    }

    @Transactional(readOnly = true)
    public List<CustomAreaSummary> summaries(UUID householdId) {
        return areasOf(householdId).stream().map(CustomAreaSummary::of).toList();
    }

    @Transactional(readOnly = true)
    public List<CustomAreaView> all(UUID householdId) {
        return areasOf(householdId).stream().map(CustomAreaView::of).toList();
    }

    @Transactional(readOnly = true)
    public CustomAreaView get(UUID householdId, String key) {
        return CustomAreaView.of(find(households.get(householdId), key));
    }

    @Transactional
    public CustomAreaView create(UUID householdId, NewArea newArea, Actor actor) {
        FamilyGroup household = households.get(householdId);
        String key = checkedKey(newArea.key());
        if (areaRepository.existsByHouseholdAndKey(household, key)) {
            throw new IllegalArgumentException("The household already has an area with the key '%s'.".formatted(key));
        }
        CustomArea area = new CustomArea(household, key);
        area.setName(required("name", newArea.name()));
        area.setIcon(required("icon", newArea.icon()));
        area.setPurpose(requiredLong("purpose", newArea.purpose()));
        area.setBlocks(checkedBlocks(newArea.blocks()));
        return saved(area, actor, "created");
    }

    @Transactional
    public CustomAreaView update(UUID householdId, String key, AreaDetails details, Actor actor) {
        CustomArea area = find(households.get(householdId), key);
        if (details.name() != null) {
            area.setName(required("name", details.name()));
        }
        if (details.icon() != null) {
            area.setIcon(details.icon());
        }
        if (details.purpose() != null) {
            area.setPurpose(requiredLong("purpose", details.purpose()));
        }
        return saved(area, actor, "updated");
    }

    /** Replaces the whole dashboard. */
    @Transactional
    public CustomAreaView setBlocks(UUID householdId, String key, List<Block> blocks, Actor actor) {
        CustomArea area = find(households.get(householdId), key);
        area.setBlocks(checkedBlocks(required("blocks", blocks)));
        return saved(area, actor, "set the blocks of");
    }

    @Transactional
    public CustomAreaView setNotes(UUID householdId, String key, UUID blockId, String text, Actor actor) {
        return changeBlock(householdId, key, blockId, actor, block -> {
            if (!(block instanceof Notes notes)) {
                throw new IllegalArgumentException("Block %s is not a notes block.".formatted(blockId));
            }
            return new Notes(notes.id(), notes.title(), requiredLong("text", text));
        });
    }

    @Transactional
    public CustomAreaView setDone(UUID householdId, String key, UUID blockId, UUID itemId, boolean done, Actor actor) {
        return changeBlock(householdId, key, blockId, actor, block -> {
            if (!(block instanceof Checklist checklist)) {
                throw new IllegalArgumentException("Block %s is not a checklist.".formatted(blockId));
            }
            if (checklist.items().stream().noneMatch(item -> item.id().equals(itemId))) {
                throw new ItemNotFoundException("The checklist has no item " + itemId + ".");
            }
            List<ChecklistItem> items = checklist.items().stream()
                    .map(item -> item.id().equals(itemId) ? new ChecklistItem(item.id(), item.text(), done, item.due()) : item)
                    .toList();
            return new Checklist(checklist.id(), checklist.title(), items);
        });
    }

    @Transactional
    public void delete(UUID householdId, String key) {
        areaRepository.delete(find(households.get(householdId), key));
    }

    private CustomAreaView changeBlock(UUID householdId, String key, UUID blockId, Actor actor, UnaryOperator<Block> change) {
        CustomArea area = find(households.get(householdId), key);
        if (area.getBlocks().stream().noneMatch(block -> block.id().equals(blockId))) {
            throw new ItemNotFoundException("The area has no block " + blockId + ".");
        }
        area.setBlocks(area.getBlocks().stream()
                .map(block -> block.id().equals(blockId) ? change.apply(block) : block)
                .toList());
        return saved(area, actor, "changed a block of");
    }

    private CustomAreaView saved(CustomArea area, Actor actor, String action) {
        area.setLastChange(actor.changeNow());
        CustomArea saved = areaRepository.save(area);
        if (actor.isAgent()) {
            log.info("Agent {} area {} in household {}", action, saved.getKey(), saved.getHousehold().getUuid());
        }
        return CustomAreaView.of(saved);
    }

    private List<CustomArea> areasOf(UUID householdId) {
        return areaRepository.findAllByHouseholdOrderByName(households.get(householdId));
    }

    private CustomArea find(FamilyGroup household, String key) {
        return areaRepository.findByHouseholdAndKey(household, key)
                .orElseThrow(() -> new ItemNotFoundException("The household has no area '%s'.".formatted(key)));
    }

    private static String checkedKey(String key) {
        String checked = required("key", key);
        if (checked.length() < 2 || checked.length() > 40 || !KEY.matcher(checked).matches()) {
            throw new IllegalArgumentException(
                    "key must be lower-case kebab-case, 2 to 40 characters, like 'pets', not '%s'.".formatted(checked));
        }
        if (FIRST_CLASS_KEYS.contains(checked)) {
            throw new IllegalArgumentException("'%s' is a built-in area. Use another key.".formatted(checked));
        }
        return checked;
    }

    /** Checks every limit, and gives an id to each block and checklist item that has none. */
    static List<Block> checkedBlocks(List<Block> blocks) {
        return atMost("blocks", blocks, MAX_BLOCKS).stream().map(CustomAreaService::checked).toList();
    }

    private static Block checked(Block block) {
        UUID id = idOrNew(block.id());
        String title = optional("block title", block.title());
        return switch (block) {
            case Figures figures -> new Figures(id, title, atMost("figures items", figures.items(), MAX_ITEMS).stream()
                    .map(item -> new Figure(required("figure label", item.label()), required("figure value", item.value())))
                    .toList());
            case Notes notes -> new Notes(id, title, requiredLong("notes text", notes.text()));
            case ItemList list -> new ItemList(id, title, atMost("list items", list.items(), MAX_ITEMS).stream()
                    .map(item -> new ListItem(required("list item text", item.text()),
                            optional("list item detail", item.detail()), item.date()))
                    .toList());
            case Checklist checklist -> new Checklist(id, title, atMost("checklist items", checklist.items(), MAX_ITEMS).stream()
                    .map(item -> new ChecklistItem(idOrNew(item.id()), required("checklist item text", item.text()),
                            item.done(), item.due()))
                    .toList());
            case Cards cards -> new Cards(id, title, atMost("cards", cards.cards(), MAX_ITEMS).stream()
                    .map(CustomAreaService::checked)
                    .toList());
        };
    }

    private static Card checked(Card card) {
        return new Card(required("card title", card.title()), optional("card subtitle", card.subtitle()),
                atMost("card fields", card.fields(), MAX_CARD_FIELDS).stream()
                        .map(field -> new CardField(required("card field label", field.label()),
                                optional("card field value", field.value()), field.date()))
                        .toList());
    }

    private static UUID idOrNew(UUID id) {
        return id == null ? UUID.randomUUID() : id;
    }
}
