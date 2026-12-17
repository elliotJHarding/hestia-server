package com.harding.meals.service.mcp;

import com.harding.meals.dto.area.AreaDtos.AreaDetails;
import com.harding.meals.dto.area.AreaDtos.NewArea;
import com.harding.meals.dto.area.AreaDtos.PolicyInput;
import com.harding.meals.dto.area.AreaDtos.VehicleInput;
import com.harding.meals.entity.agent.AgentTokenClass;
import com.harding.meals.entity.area.AreaIcon;
import com.harding.meals.entity.area.Block;
import com.harding.meals.entity.area.PolicyKind;
import com.harding.meals.entity.area.PremiumFrequency;
import com.harding.meals.service.area.*;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.harding.meals.service.mcp.McpSchemas.*;
import static java.util.Map.entry;

/**
 * The area dashboard tools: Cars, Insurance, the areas that the agent makes, and the dates coming up
 * in all of them. The record tools write at once with no approval. They cannot delete: members delete in the app.
 */
@Component
public class AreaTools implements McpToolSet {

    static final int DEFAULT_UPCOMING_DAYS = 90;

    private static final String REPLACES_EVERY_FIELD = " With id, it replaces every field, so read the item first "
            + "and send the fields you keep. A member's correction in lastChange is newer than an email: keep it.";

    private final VehicleService vehicles;
    private final InsurancePolicyService policies;
    private final CustomAreaService areas;
    private final UpcomingDatesService upcomingDates;
    private final McpTools mcpTools;

    public AreaTools(VehicleService vehicles, InsurancePolicyService policies, CustomAreaService areas,
                     UpcomingDatesService upcomingDates, McpTools mcpTools) {
        this.vehicles = vehicles;
        this.policies = policies;
        this.areas = areas;
        this.upcomingDates = upcomingDates;
        this.mcpTools = mcpTools;
    }

    /**
     * The reader agent saves the cars and policies that it finds in mail. It also lists them, because a save
     * with an id replaces every field, and because it must not add a car or a policy twice.
     */
    private static final Set<String> READER_TOOLS =
            Set.of("list_vehicles", "list_insurance_policies", "save_vehicle", "save_insurance_policy");

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        List<SyncToolSpecification> all = allTools();
        return tokenClass == AgentTokenClass.MAIN
                ? all
                : all.stream().filter(tool -> READER_TOOLS.contains(tool.tool().name())).toList();
    }

    private List<SyncToolSpecification> allTools() {
        return List.of(
                mcpTools.read("list_vehicles",
                        "The household's cars (the Cars area), with MOT, service and road tax dates, and the renewal "
                                + "of the CAR insurance policy that names each car.",
                        Map.of(),
                        (household, args) -> vehicles.list(household)),
                mcpTools.read("list_insurance_policies",
                        "The household's insurance policies (the Insurance area), by renewal date.",
                        Map.of(),
                        (household, args) -> policies.list(household)),
                mcpTools.read("list_areas",
                        "The areas that you made for the household, each with its dashboard blocks.",
                        Map.of(),
                        (household, args) -> areas.all(household)),
                mcpTools.read("get_upcoming_dates",
                        "The dates coming up in every area, from today: MOTs, service and road tax dates, insurance "
                                + "renewals, and the dates in the areas that you made.",
                        Map.of("days", integer("How many days from today, 1 to %d. Default: %d."
                                .formatted(UpcomingDatesService.MAX_DAYS, DEFAULT_UPCOMING_DAYS))),
                        (household, args) -> upcomingDates.upcoming(household,
                                args.integer("days", DEFAULT_UPCOMING_DAYS), LocalDate.now())),

                mcpTools.record("save_vehicle",
                        "Adds a car to the Cars area, or with id, changes one. The change shows in the app at once."
                                + REPLACES_EVERY_FIELD,
                        vehicleProperties(), List.of("name"),
                        (household, args) -> vehicles.save(household, args.uuid("id"),
                                args.as(VehicleInput.class, "id"), Actor.AGENT)),
                mcpTools.record("save_insurance_policy",
                        "Adds a policy to the Insurance area, or with id, changes one. The change shows in the app at once."
                                + REPLACES_EVERY_FIELD,
                        policyProperties(), List.of("kind", "name"),
                        (household, args) -> policies.save(household, args.uuid("id"),
                                args.as(PolicyInput.class, "id"), Actor.AGENT)),
                mcpTools.record("create_area",
                        "Makes a new area in the Hestia app, for a part of household life that no area covers, "
                                + "with a dashboard that you design from blocks. Check list_areas first.",
                        Map.ofEntries(
                                entry("key", string("Lower-case kebab-case, 2 to 40 characters, like 'pets'. Chats in the area store it.")),
                                entry("name", string("The area name that members see, like 'Pets'.")),
                                entry("icon", iconSchema()),
                                entry("purpose", string("What the area is for. You get it as context in the area's chats.")),
                                entry("blocks", blocksSchema())),
                        List.of("key", "name", "icon", "purpose"),
                        (household, args) -> areas.create(household, args.as(NewArea.class), Actor.AGENT)),
                mcpTools.record("update_area",
                        "Changes the name, icon or purpose of an area that you made. A field you leave out keeps its value.",
                        Map.of(
                                "key", string("The area's key."),
                                "name", string("The new name."),
                                "icon", iconSchema(),
                                "purpose", string("The new purpose.")),
                        List.of("key"),
                        (household, args) -> areas.update(household, args.string("key"),
                                args.as(AreaDetails.class, "key"), Actor.AGENT)),
                mcpTools.record("set_area_blocks",
                        "Replaces the whole dashboard of an area that you made. To keep a block or a checklist item, "
                                + "send it back with its id: members tick checklist items and edit notes in the app.",
                        Map.of("key", string("The area's key."), "blocks", blocksSchema()),
                        List.of("key", "blocks"),
                        (household, args) -> areas.setBlocks(household, args.string("key"),
                                args.as(BlocksArgument.class, "key").blocks(), Actor.AGENT)));
    }

    private record BlocksArgument(List<Block> blocks) {
    }

    private static Map<String, Object> vehicleProperties() {
        return Map.ofEntries(
                entry("id", id("The vehicle's id from list_vehicles. Leave out to add a car.")),
                entry("name", string("Make and model, like 'VW Golf'.")),
                entry("registration", string("The number plate.")),
                entry("mainDriver", string("The member who drives it most.")),
                entry("mileageKm", integer("The odometer reading, in kilometres.")),
                entry("motDue", date("When the next MOT is due.")),
                entry("serviceDue", date("When the next service is due.")),
                entry("serviceDueKm", integer("The odometer reading, in kilometres, at which the next service is due.")),
                entry("roadTaxDue", date("When the road tax runs out.")),
                entry("notes", string("Anything else, at most 2,000 characters.")));
    }

    private static Map<String, Object> policyProperties() {
        return Map.ofEntries(
                entry("id", id("The policy's id from list_insurance_policies. Leave out to add a policy.")),
                entry("kind", oneOf("What the policy covers.", PolicyKind.values())),
                entry("name", string("A short name, like 'Golf car insurance'.")),
                entry("provider", string("The insurer.")),
                entry("policyNumber", string("The policy number.")),
                entry("vehicleId", id("For a CAR policy only: the id of the car from list_vehicles.")),
                entry("coverSummary", string("What is covered, in one line.")),
                entry("renewalDate", date("When the policy renews or ends.")),
                entry("premium", number("The premium, in pounds.")),
                entry("premiumFrequency", oneOf("How often the premium is paid.", PremiumFrequency.values())),
                entry("notes", string("Anything else, at most 2,000 characters.")));
    }

    private static Map<String, Object> iconSchema() {
        return oneOf("The area's icon.", Arrays.stream(AreaIcon.values())
                .map(icon -> icon.name().toLowerCase())
                .toArray(String[]::new));
    }

    /**
     * The block types, in the shape of {@link Block}. The app draws each type in a fixed style, in the order given.
     * Every string has at most 200 characters, except a notes text, which has at most 2,000.
     */
    private static Map<String, Object> blocksSchema() {
        Map<String, Object> blockId = id("Leave out for a new block. Send it back to keep a block.");
        Map<String, Object> title = string("A heading over the block. Optional.");
        List<Map<String, Object>> blockTypes = List.of(
                block("figures", "Key figures, like 'Monthly cost: £38'.", Map.of(
                        "id", blockId, "title", title,
                        "items", arrayOf("At most 50.", Map.of(
                                "label", string("The label."), "value", string("The value, as text.")), "label", "value"))),
                block("notes", "Free text.", Map.of(
                        "id", blockId, "title", title, "text", string("At most 2,000 characters."))),
                block("list", "A list of things, each with an optional date.", Map.of(
                        "id", blockId, "title", title,
                        "items", arrayOf("At most 50.", Map.of(
                                "text", string("The item."), "detail", string("A second line. Optional."),
                                "date", date("A date for the item. Optional. It shows in upcoming dates.")), "text"))),
                block("checklist", "Things to do, which members tick in the app.", Map.of(
                        "id", blockId, "title", title,
                        "items", arrayOf("At most 50.", Map.of(
                                "id", id("Leave out for a new item. Send it back to keep the item and its tick."),
                                "text", string("The thing to do."), "done", bool("Ticked."),
                                "due", date("When it is due. Optional. An unticked item shows in upcoming dates.")), "text"))),
                block("cards", "One card per thing, like one per pet, each with labelled fields.", Map.of(
                        "id", blockId, "title", title,
                        "cards", arrayOf("At most 50.", Map.of(
                                "title", string("The card's name, like 'Biscuit'."),
                                "subtitle", string("A second line. Optional."),
                                "fields", arrayOf("At most 12.", Map.of(
                                        "label", string("The field label, like 'Vaccination'."),
                                        "value", string("The value as text. Optional."),
                                        "date", date("A date. Optional. It shows in upcoming dates.")), "label")), "title"))));
        return Map.of("type", "array", "maxItems", 12,
                "description", "The dashboard, at most 12 blocks, in display order.",
                "items", Map.of("oneOf", blockTypes));
    }

    private static Map<String, Object> block(String type, String description, Map<String, Object> properties) {
        Map<String, Object> withType = new HashMap<>(properties);
        withType.put("type", Map.of("const", type));
        Map<String, Object> schema = new HashMap<>(McpSchemas.object(withType, List.of("type")));
        schema.put("description", description);
        return schema;
    }
}
