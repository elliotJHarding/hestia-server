package com.harding.hestia.service.mcp;

import com.harding.hestia.dto.area.AreaDtos.HouseInput;
import com.harding.hestia.dto.area.AreaDtos.HouseItemInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.area.DateSource;
import com.harding.hestia.entity.area.HouseItemKind;
import com.harding.hestia.entity.area.Tenure;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.HouseItemService;
import com.harding.hestia.service.area.HouseService;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static com.harding.hestia.service.mcp.AreaTools.AGENT_BASIS;
import static com.harding.hestia.service.mcp.AreaTools.AGENT_DATE_SOURCE;
import static com.harding.hestia.service.mcp.AreaTools.REPLACES_EVERY_FIELD;
import static com.harding.hestia.service.mcp.McpSchemas.*;
import static java.util.Map.entry;

/** The House area tools, for the main agent only: the home, its safety checks, appliances and tradespeople. */
@Component
public class HouseTools implements McpToolSet {

    private final HouseService houses;
    private final HouseItemService items;
    private final McpTools mcpTools;

    public HouseTools(HouseService houses, HouseItemService items, McpTools mcpTools) {
        this.houses = houses;
        this.items = items;
        this.mcpTools = mcpTools;
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        if (tokenClass != AgentTokenClass.MAIN) {
            return List.of();
        }
        return List.of(
                mcpTools.read("get_house",
                        "The household's home (the House area): address, council tax, energy rating, heating, and "
                                + "where things are. Null until a member or you save it.",
                        Map.of(),
                        (household, args) -> houses.get(household).orElse(null)),
                mcpTools.read("list_house_items",
                        "The House area's items: safety checks that repeat, appliances with their warranties, and "
                                + "tradespeople. By kind, then due date.",
                        Map.of(),
                        (household, args) -> items.list(household)),
                mcpTools.record("save_house",
                        "Saves the household's home. The fields you leave out keep their values. You can fill only an "
                                + "empty field: a field that has a value keeps it, so tell the member what you found.",
                        houseProperties(), List.of(),
                        (household, args) -> houses.save(household, args.as(HouseInput.class), Actor.AGENT)),
                mcpTools.record("save_house_item",
                        "Adds a check, an appliance or a tradesperson to the House area, or with id, changes one."
                                + REPLACES_EVERY_FIELD + " With no id and a kind and name that the household "
                                + "already has, it changes that item, and the fields you leave out keep their values.",
                        itemProperties(), List.of("kind", "name"),
                        (household, args) -> items.save(household, args.uuid("id"),
                                args.as(HouseItemInput.class, "id", "clear"),
                                args.names("clear", HouseItemService.CLEARABLE_DATES), Actor.AGENT)));
    }

    private static Map<String, Object> houseProperties() {
        return Map.ofEntries(
                entry("address", string("One line, like '9 Example Close, Wokingham'. No postcode.")),
                entry("postcode", string("The postcode.")),
                entry("propertyType", string("Like 'Detached house' or 'Ground floor flat'.")),
                entry("bedrooms", integer("The number of bedrooms.")),
                entry("floorAreaM2", integer("The floor area in square metres, from the EPC.")),
                entry("tenure", oneOf("Whether the household owns or rents it.", Tenure.values())),
                entry("since", date("When the household moved in.")),
                entry("councilTaxBand", string("The council tax band: one letter, A to I.")),
                entry("council", string("The council, like 'Wokingham Borough Council'.")),
                entry("energyRating", string("The EPC rating: one letter, A to G.")),
                entry("energyScore", integer("The EPC score, 1 to 100.")),
                entry("energyValidUntil", date("When the EPC runs out.")),
                entry("heating", string("The heating, like 'Gas boiler, Worcester Greenstar 30i, 2016'.")),
                entry("stopcock", string("Where the water stopcock is.")),
                entry("fuseBox", string("Where the fuse box is.")),
                entry("gasMeter", string("Where the gas meter is.")),
                entry("electricityMeter", string("Where the electricity meter is.")),
                entry("spareKey", string("Where the spare key is, in words that only the household understands.")),
                entry("notes", string("Anything else, at most 2,000 characters.")));
    }

    private static Map<String, Object> itemProperties() {
        return Map.ofEntries(
                entry("clear", McpSchemas.clear(HouseItemService.CLEARABLE_DATES)),
                entry("id", id("The item's id from list_house_items. Leave out to add an item.")),
                entry("kind", oneOf("CHECK: a safety check that repeats. APPLIANCE: a thing the household owns, with "
                        + "its warranty. CONTACT: a tradesperson the household used.", HouseItemKind.values())),
                entry("name", string("Like 'Boiler service', 'Washing machine' or 'Plumber'.")),
                entry("detail", string("Make and model, or the person's or the firm's name.")),
                entry("lastDone", date("CHECK: when it was last done. APPLIANCE: when it was bought. CONTACT: the "
                        + "day of the last job.")),
                entry("dueOn", date("CHECK: when it is next due. APPLIANCE: when the warranty ends. Not for a CONTACT.")),
                entry("dueOnSource", oneOf(AGENT_DATE_SOURCE, DateSource.EMAIL, DateSource.ESTIMATED)),
                entry("dueOnBasis", string(AGENT_BASIS)),
                entry("everyMonths", integer("CHECK only: how often it repeats, in months, 1 to 240.")),
                entry("phone", string("CONTACT only: the phone number.")),
                entry("cost", number("In pounds: the last job, or the price paid.")),
                entry("notes", string("Anything else, at most 2,000 characters.")));
    }
}
