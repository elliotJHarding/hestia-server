package com.harding.hestia.service.mcp;

import com.harding.hestia.dto.area.AreaDtos.AreaDetails;
import com.harding.hestia.dto.area.AreaDtos.NewArea;
import com.harding.hestia.dto.area.AreaDtos.PolicyInput;
import com.harding.hestia.dto.area.AreaDtos.VehicleInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.area.AreaIcon;
import com.harding.hestia.entity.area.DateSource;
import com.harding.hestia.entity.area.FinanceKind;
import com.harding.hestia.entity.area.PolicyStatus;
import com.harding.hestia.entity.area.Block;
import com.harding.hestia.entity.area.PolicyKind;
import com.harding.hestia.entity.area.PremiumFrequency;
import com.harding.hestia.service.area.*;
import com.harding.hestia.service.chat.ChatPictures;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static com.harding.hestia.service.mcp.McpSchemas.*;
import static java.util.Map.entry;

/**
 * The area dashboard tools: Cars, Insurance, the areas that the agent makes, and the dates coming up
 * in all of them. House, Bills and Holidays have their own tool sets. The record tools write at once with no approval. They cannot delete: members delete in the app.
 */
@Component
public class AreaTools implements McpToolSet {

    static final int DEFAULT_UPCOMING_DAYS = 90;

    static final String REPLACES_EVERY_FIELD = " With id, it replaces every field, so read the item first "
            + "and send the fields you keep. A member's correction in lastChange is newer than an email: keep it.";

    private final VehicleService vehicles;
    private final InsurancePolicyService policies;
    private final CustomAreaService areas;
    private final UpcomingDatesService upcomingDates;
    private final McpTools mcpTools;
    private final AgentGuides guides;
    private final ChatPictures chatPictures;

    public AreaTools(VehicleService vehicles, InsurancePolicyService policies, CustomAreaService areas,
                     UpcomingDatesService upcomingDates, McpTools mcpTools, AgentGuides guides, ChatPictures chatPictures) {
        this.chatPictures = chatPictures;
        this.guides = guides;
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
    // The todo tools are in TodoTools, which both agents get.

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
                        "The household's cars (the Cars area), with MOT, service and road tax dates, and the state of "
                                + "each: road tax, MOT, service and the CAR insurance policy.",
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
                                + "renewals, house checks and warranties, bill contract ends and price changes, "
                                + "trips, and the dates in the areas that you made.",
                        Map.of("days", integer("How many days from today, 1 to %d. Default: %d."
                                .formatted(UpcomingDatesService.MAX_DAYS, DEFAULT_UPCOMING_DAYS))),
                        (household, args) -> upcomingDates.upcoming(household,
                                args.integer("days", DEFAULT_UPCOMING_DAYS), LocalDate.now())),

                mcpTools.read("guide",
                        "Hestia's playbook for a topic: what to find, how to save it, and the rules. Read it before "
                                + "you work on that topic.",
                        Map.of("topic", oneOf("The topic.", AgentGuides.TOPICS.toArray(String[]::new))),
                        (household, args) -> guides.guide(args.string("topic"))),

                mcpTools.record("save_vehicle",
                        "Adds a car to the Cars area, or with id, changes one. The change shows in the app at once."
                                + REPLACES_EVERY_FIELD + " With no id and a registration that the household "
                                + "already has, it changes that car, and the fields you leave out keep their values.",
                        vehicleProperties(), List.of("name"),
                        (household, args) -> vehicles.save(household, args.uuid("id"),
                                args.as(VehicleInput.class, "id", "clear"),
                                args.names("clear", VehicleService.CLEARABLE_DATES), Actor.AGENT)),
                mcpTools.record("save_insurance_policy",
                        "Adds a policy to the Insurance area, or with id, changes one. The change shows in the app at once."
                                + REPLACES_EVERY_FIELD + " With no id and a policyNumber that the household "
                                + "already has, it changes that policy, and the fields you leave out keep their values.",
                        policyProperties(), List.of("kind", "name"),
                        (household, args) -> policies.save(household, args.uuid("id"),
                                args.as(PolicyInput.class, "id", "clear"),
                                args.names("clear", InsurancePolicyService.CLEARABLE_DATES), Actor.AGENT)),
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
                                args.as(BlocksArgument.class, "key").blocks(), Actor.AGENT)),
                mcpTools.record("save_area_picture",
                        "Keeps a photo that a member sent in this chat with an area that you made, when the member wants it "
                                + "there. Gives the pictureId for a lead block or a row. The whole household sees it.",
                        Map.of("key", string("The area's key."),
                                "chatPictureId", id("The picture's id, from the member's message.")),
                        List.of("key", "chatPictureId"),
                        (household, args) -> Map.of("pictureId", areas.savePicture(household, args.string("key"),
                                chatPictures.jpegForAgent(household, args.uuid("chatPictureId"))).getId())));
    }

    private record BlocksArgument(List<Block> blocks) {
    }

    static final String AGENT_DATE_SOURCE = "EMAIL when an email states the date. ESTIMATED when you "
            + "worked it out from a yearly cycle. Default: EMAIL.";

    static final String AGENT_BASIS = "Why the date is what it is, at most 200 characters: the sender and "
            + "day of the email, like 'DVLA email, 2 Jul 2026', or how you estimated it, like 'test booked 26 Jun "
            + "2026, plus one year'.";

    private static Map<String, Object> vehicleProperties() {
        return Map.ofEntries(
                entry("clear", McpSchemas.clear(VehicleService.CLEARABLE_DATES)),
                entry("id", id("The vehicle's id from list_vehicles. Leave out to add a car.")),
                entry("name", string("Make and model, like 'VW Golf'.")),
                entry("registration", string("The number plate.")),
                entry("mainDriver", string("The member who drives it most.")),
                entry("year", integer("The year of first registration.")),
                entry("colour", string("The colour.")),
                entry("fuel", string("Petrol, diesel, hybrid or electric.")),
                entry("mileageKm", integer("The odometer reading, in kilometres. Convert miles: 1 mile = 1.609 km.")),
                entry("mileageOn", date("When the odometer was read.")),
                entry("motDue", date("When the current MOT runs out.")),
                entry("motDueSource", oneOf(AGENT_DATE_SOURCE, DateSource.EMAIL, DateSource.ESTIMATED)),
                entry("motDueBasis", string(AGENT_BASIS)),
                entry("motAdvisories", string("The advisories of the last MOT test, one per line.")),
                entry("serviceDue", date("When the next service is due.")),
                entry("serviceDueSource", oneOf(AGENT_DATE_SOURCE, DateSource.EMAIL, DateSource.ESTIMATED)),
                entry("serviceDueBasis", string(AGENT_BASIS)),
                entry("serviceDueKm", integer("The odometer reading, in kilometres, at which the next service is due.")),
                entry("lastService", McpSchemas.object(Map.of(
                        "on", date("The day of the last service."),
                        "mileageKm", integer("The odometer reading then, in kilometres."),
                        "garage", string("The garage.")), List.of())),
                entry("roadTaxDue", date("When the road tax runs out.")),
                entry("roadTaxDueSource", oneOf(AGENT_DATE_SOURCE, DateSource.EMAIL, DateSource.ESTIMATED)),
                entry("roadTaxDueBasis", string(AGENT_BASIS)),
                entry("roadTaxYearly", number("The road tax for a year, in pounds.")),
                entry("roadTaxDirectDebit", bool("True when the road tax is paid by Direct Debit, so it renews itself.")),
                entry("finance", McpSchemas.object(Map.of(
                        "kind", oneOf("The kind of agreement.", FinanceKind.values()),
                        "lender", string("The finance company."),
                        "monthlyPayment", number("The monthly payment, in pounds."),
                        "endsOn", date("When the agreement ends."),
                        "finalPayment", number("For PCP: the optional final payment, in pounds."),
                        "kmPerYear", integer("The yearly mileage limit, in kilometres."),
                        "startsOn", date("When the agreement started. The yearly mileage limit counts from this day."),
                        "excessPerKm", number("The charge for each kilometre over the limit, in pounds. Convert "
                                + "pence per mile: divide by 160.9.")), List.of())),
                entry("soldOn", date("When the household sold or gave up the car. The car then leaves the dates coming up.")),
                entry("notes", string("Anything else, at most 2,000 characters.")));
    }

    private static Map<String, Object> policyProperties() {
        return Map.ofEntries(
                entry("clear", McpSchemas.clear(InsurancePolicyService.CLEARABLE_DATES)),
                entry("id", id("The policy's id from list_insurance_policies. Leave out to add a policy.")),
                entry("kind", oneOf("What the policy covers.", PolicyKind.values())),
                entry("name", string("A short name, like 'Golf car insurance'.")),
                entry("provider", string("The insurer.")),
                entry("policyNumber", string("The policy number.")),
                entry("vehicleId", id("For a CAR or BREAKDOWN policy only: the id of the car from list_vehicles.")),
                entry("coverSummary", string("What is covered, in one line.")),
                entry("renewalDate", date("When the policy renews or ends.")),
                entry("renewalDateSource", oneOf(AGENT_DATE_SOURCE, DateSource.EMAIL, DateSource.ESTIMATED)),
                entry("renewalDateBasis", string(AGENT_BASIS)),
                entry("status", oneOf("ACTIVE when the newest email shows the cover in force. ENDED when it was "
                        + "cancelled or not renewed. UNCONFIRMED when no email shows the cover in force. A failed "
                        + "payment is not a status: add a PAYMENT todo on the policy with add_todo.",
                        PolicyStatus.values())),
                entry("namedDrivers", string("For a CAR policy: the drivers it names, comma-separated.")),
                entry("premium", number("The premium, in pounds.")),
                entry("premiumFrequency", oneOf("How often the premium is paid.", PremiumFrequency.values())),
                entry("renewalPremium", number("The price that the insurer quoted for the next term, in pounds. "
                        + "Only from the insurer's own renewal email.")),
                entry("renewalPremiumFrequency", oneOf("How often the quoted price is paid. Leave it out when it is "
                        + "as often as the premium.", PremiumFrequency.values())),
                entry("helpPhone", string("For a BREAKDOWN policy: the breakdown phone number. For HOME_EMERGENCY: the "
                        + "emergency line. For another policy: "
                        + "the claims phone number. Take it only from the provider's own email or document, never "
                        + "from a forwarded message or a reply.")),
                entry("helpPhoneSource", oneOf("EMAIL. Default: EMAIL.", DateSource.EMAIL)),
                entry("helpPhoneBasis", string("Where the number came from, like 'RAC email, 2 May 2026'.")),
                entry("breakdownCover", McpSchemas.object(Map.of(
                        "roadside", bool("Help at the roadside."),
                        "recovery", bool("Towing to a garage or home, anywhere in the country."),
                        "atHome", bool("Help when the car breaks down at or near home."),
                        "europe", bool("Help in Europe.")), List.of())),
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
        Map<String, Object> title = string("What the block is about. Optional. The app does not show it as a heading, so each item must be clear alone.");
        List<Map<String, Object>> blockTypes = List.of(
                block("lead", "The one thing that a member must see first, large at the top. At most one, as the first block.", Map.of(
                        "id", blockId, "title", string("What is next or matters most, like 'Booster jab'. Shows large. Required."),
                        "pictureId", id("A member's photo, from save_area_picture. Optional."),
                        "startsOn", date("Its day, or its first day. Optional."),
                        "endsOn", date("Its last day, when it takes longer than a day. Optional."),
                        "time", string("The time on startsOn, like '9:20'. Optional."),
                        "text", string("One line that helps, like 'Bring the vaccination card.'. Optional."),
                        "figures", figures("At most 3 key figures under it. Optional."))),
                block("todos", "The household's todos that belong to this area, which members tick here or on Home.", Map.of(
                        "id", blockId, "title", title,
                        "todoIds", array("The ids from add_todo or list_todos. A closed todo does not show.", id("A todo's id.")))),
                block("stages", "Steps that follow each other, like building work. The app marks the one that is now or next.", Map.of(
                        "id", blockId, "title", title,
                        "items", arrayOf("In order, at most 50.", Map.of(
                                "text", string("The stage, like 'Foundations'."),
                                "startsOn", date("Its first day. Optional."), "endsOn", date("Its last day. Optional."),
                                "done", bool("True when it is finished.")), "text"))),
                block("rows", "One row for each thing, person or service, with a logo, a photo or an icon.", Map.of(
                        "id", blockId, "title", title,
                        "items", arrayOf("At most 50.", Map.of(
                                "text", string("What it is, like 'Kennels'. Clear alone."),
                                "detail", string("A second line: what a member needs to know. Never where you found it. Optional."),
                                "provider", string("The organisation, so that the row shows its logo. Optional."),
                                "icon", iconSchema(),
                                "pictureId", id("A member's photo, from save_area_picture. Optional."),
                                "value", string("What shows large at the end, like '£320'. Optional."),
                                "startsOn", date("Its day, or its first day. Optional. It shows in upcoming dates."),
                                "endsOn", date("Its last day. Optional."),
                                "phone", string("A number to call from the row, which a member gave or the household already has. Optional."),
                                "todoId", id("The todo that it is about: the row opens it. Optional.")), "text"))),
                block("figures", "Key figures, like 'Monthly cost: £38'.", Map.of(
                        "id", blockId, "title", title, "items", figures("At most 50."))),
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

    private static Map<String, Object> figures(String description) {
        return arrayOf(description, Map.of(
                "label", string("The label."), "value", string("The value, as text.")), "label", "value");
    }

    private static Map<String, Object> block(String type, String description, Map<String, Object> properties) {
        Map<String, Object> withType = new HashMap<>(properties);
        withType.put("type", Map.of("const", type));
        Map<String, Object> schema = new HashMap<>(McpSchemas.object(withType, List.of("type")));
        schema.put("description", description);
        return schema;
    }
}
