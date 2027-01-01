package com.harding.hestia.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatTask;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.dto.area.AreaDtos.TodoInput;
import com.harding.hestia.dto.area.AreaDtos.HouseInput;
import com.harding.hestia.repository.AgentTokenRepository;
import com.harding.hestia.repository.BillRepository;
import com.harding.hestia.repository.ChatConversationRepository;
import com.harding.hestia.repository.CustomAreaRepository;
import com.harding.hestia.repository.HouseItemRepository;
import com.harding.hestia.repository.HouseRepository;
import com.harding.hestia.repository.InsurancePolicyRepository;
import com.harding.hestia.repository.MeterReadingRepository;
import com.harding.hestia.repository.QuestionRepository;
import com.harding.hestia.repository.TodoRepository;
import com.harding.hestia.repository.TripRepository;
import com.harding.hestia.repository.VehicleRepository;
import com.harding.hestia.service.agent.AgentTokenService;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.HouseService;
import com.harding.hestia.service.area.QuestionService;
import com.harding.hestia.service.area.TodoService;
import com.harding.hestia.service.area.VehicleService;
import com.harding.hestia.util.VehicleInputBuilder;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.StreamSupport;

import static java.util.Map.entry;
import static org.assertj.core.api.Assertions.assertThat;

/**
 * The agent's area tools, called through a real MCP client over HTTP.
 * Not transactional: the MCP servlet works on its own request thread, so each test makes its own households.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class McpAreaToolsIntegrationTest extends BaseControllerTest {

    @Autowired
    private AgentTokenService agentTokenService;
    @Autowired
    private AgentTokenRepository agentTokenRepository;
    @Autowired
    private VehicleRepository vehicleRepository;
    @Autowired
    private VehicleService vehicles;
    @Autowired
    private InsurancePolicyRepository policyRepository;
    @Autowired
    private TripRepository tripRepository;
    @Autowired
    private CustomAreaRepository areaRepository;
    @Autowired
    private TodoRepository todoRepository;
    @Autowired
    private QuestionRepository questionRepository;
    @Autowired
    private QuestionService questions;
    @Autowired
    private TodoService todos;
    @Autowired
    private HouseService houses;
    @Autowired
    private HouseRepository houseRepository;
    @Autowired
    private HouseItemRepository houseItemRepository;
    @Autowired
    private BillRepository billRepository;
    @Autowired
    private MeterReadingRepository readingRepository;

    @Autowired
    private ChatConversationRepository conversations;

    @Value("${server.servlet.context-path:}")
    private String contextPath;

    private FamilyGroup household;
    private AppUser alex;
    private McpTestClient agent;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        household = createTestFamilyGroup("Harding");
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", household);
        agent = new McpTestClient("http://localhost:" + port, contextPath + "/mcp",
                agentTokenService.issue(alex, AgentTokenClass.MAIN).secret(), objectMapper);
    }

    @AfterEach
    void removeHousehold() {
        agent.close();
        questionRepository.deleteAll(questionRepository.findAllByHouseholdOrderByAskedAt(household));
        todoRepository.deleteAll(todoRepository.findAllByHousehold(household));
        billRepository.findAllByHousehold(household)
                .forEach(bill -> readingRepository.deleteAll(readingRepository.findAllByBillOrderByReadOnDesc(bill)));
        billRepository.deleteAll(billRepository.findAllByHousehold(household));
        houseItemRepository.deleteAll(houseItemRepository.findAllByHousehold(household));
        houseRepository.findByHousehold(household).ifPresent(houseRepository::delete);
        policyRepository.deleteAll(policyRepository.findAllByHousehold(household));
        vehicleRepository.deleteAll(vehicleRepository.findAllByHouseholdOrderByName(household));
        tripRepository.deleteAll(tripRepository.findAllByHousehold(household));
        areaRepository.deleteAll(areaRepository.findAllByHouseholdOrderByName(household));
        agentTokenRepository.deleteAll(agentTokenRepository.findAllByHouseholdOrderByCreatedAt(household));
        conversations.deleteAll(conversations.findAllByOwnerOrderByUpdatedAtDesc(alex));
        appUserRepository.delete(alex);
        familyGroupRepository.delete(household);
    }

    @Test
    void theAgentSavesATripAndLinksATodoToIt() {
        LocalDate start = LocalDate.now().plusDays(30);
        JsonNode trip = agent.call("save_trip", Map.of("name", "Forest week", "startsOn", start.toString(),
                "endsOn", start.plusDays(4).toString(), "datesSource", "CALENDAR", "datesBasis", "Leave calendar",
                "bookings", List.of(Map.of("kind", "STAY", "state", "BOOKED", "name", "Lodge", "provider", "Forest Lodges"))));

        agent.call("add_todo", Map.of("title", "Book archery", "kind", "OTHER", "tripId", trip.get("id").asText()));

        JsonNode listed = agent.call("list_trips", Map.of()).get(0);
        assertThat(listed.get("datesSource").asText()).isEqualTo("CALENDAR");
        assertThat(listed.at("/statuses/stay/state").asText()).isEqualTo("BOOKED");
        assertThat(agent.call("list_todos", Map.of()).get(0).get("tripId")).isEqualTo(listed.get("id"));
        assertThat(agent.call("list_missing_logos", Map.of()).toString()).contains("Forest Lodges");
    }

    @Test
    void theAgentMakesAnAreaAndReadsItBack() {
        agent.call("create_area", Map.of(
                "key", "pets", "name", "Pets", "icon", "paw", "purpose", "Keep track of the pets.",
                "blocks", List.of(
                        Map.of("type", "figures", "items", List.of(Map.of("label", "Monthly cost", "value", "£38"))),
                        Map.of("type", "cards", "title", "Animals", "cards", List.of(Map.of(
                                "title", "Biscuit", "fields", List.of(Map.of("label", "Vaccination", "date", "2027-03-12"))))))));

        JsonNode areas = agent.call("list_areas", Map.of());

        assertThat(areas.findValuesAsText("key")).containsExactly("pets");
        JsonNode pets = areas.get(0);
        assertThat(pets.at("/blocks/0/type").asText()).isEqualTo("figures");
        assertThat(pets.at("/blocks/0/id").asText()).as("a server-assigned block id").isNotBlank();
        assertThat(pets.at("/blocks/1/cards/0/fields/0/date").asText()).isEqualTo("2027-03-12");
        assertThat(pets.at("/lastChange/by").asText()).isEqualTo("agent");
    }

    @Test
    void setAreaBlocksKeepsTheIdsThatTheAgentSendsBack() {
        JsonNode pets = agent.call("create_area", Map.of("key", "pets", "name", "Pets", "icon", "paw",
                "purpose", "Pets.", "blocks", List.of(Map.of("type", "checklist",
                        "items", List.of(Map.of("text", "Flea treatment", "done", true))))));
        String blockId = pets.at("/blocks/0/id").asText();
        String itemId = pets.at("/blocks/0/items/0/id").asText();

        JsonNode changed = agent.call("set_area_blocks", Map.of("key", "pets", "blocks", List.of(
                Map.of("type", "notes", "text", "Vet: Oak Vets"),
                Map.of("type", "checklist", "id", blockId, "items", List.of(
                        Map.of("id", itemId, "text", "Flea treatment", "done", true))))));

        assertThat(changed.at("/blocks/0/type").asText()).isEqualTo("notes");
        assertThat(changed.at("/blocks/1/id").asText()).isEqualTo(blockId);
        assertThat(changed.at("/blocks/1/items/0/id").asText()).isEqualTo(itemId);
    }

    @Test
    void theAgentSavesACarAndItsInsuranceAndSeesTheirDatesComingUp() {
        LocalDate motDue = LocalDate.now().plusDays(25);
        String golf = agent.call("save_vehicle", Map.of("name", "VW Golf", "motDue", motDue.toString())).get("id").asText();
        agent.call("save_insurance_policy", Map.of("kind", "CAR", "name", "Golf insurance", "vehicleId", golf,
                "renewalDate", LocalDate.now().plusDays(40).toString(), "premium", 42.5, "premiumFrequency", "MONTHLY"));

        JsonNode car = agent.call("list_vehicles", Map.of()).get(0);
        JsonNode upcoming = agent.call("get_upcoming_dates", Map.of("days", 60));

        assertThat(car.get("lastChange").get("name").asText()).isEqualTo("Hestia");
        assertThat(car.at("/statuses/insurance/state").asText()).isEqualTo("OK");
        assertThat(car.at("/statuses/insurance/date").asText()).isEqualTo(LocalDate.now().plusDays(40).toString());
        assertThat(car.at("/statuses/mot/state").asText()).isEqualTo("DUE_SOON");
        assertThat(upcoming.findValuesAsText("title")).containsExactly("VW Golf MOT", "Golf insurance renewal");
    }

    @Test
    void theAgentSavesWhatOwningACarInvolvesAndMarksEstimatedDates() {
        LocalDate motDue = LocalDate.now().plusDays(20);
        String golf = agent.call("save_vehicle", Map.ofEntries(
                entry("name", "VW Golf"), entry("registration", "AB12 CDE"), entry("year", 2019), entry("fuel", "Petrol"),
                entry("motDue", motDue.toString()), entry("motDueSource", "ESTIMATED"),
                entry("motDueBasis", "test booked 26 Jun 2026, plus one year"),
                entry("roadTaxDue", LocalDate.now().plusDays(30).toString()), entry("roadTaxDirectDebit", true),
                entry("lastService", Map.of("on", "2026-01-12", "mileageKm", 61_000, "garage", "Kwik Fit")),
                entry("finance", Map.of("kind", "PCP", "lender", "VW Finance", "monthlyPayment", 289,
                        "endsOn", LocalDate.now().plusDays(50).toString(), "startsOn", "2025-03-31",
                        "excessPerKm", 0.08)))).get("id").asText();
        agent.call("save_insurance_policy", Map.of("kind", "BREAKDOWN", "name", "RAC breakdown cover",
                "vehicleId", golf, "status", "ACTIVE", "helpPhone", "0333 2000 999", "helpPhoneBasis", "RAC email, 2 May 2026",
                "breakdownCover", Map.of("roadside", true, "recovery", true, "atHome", false)));

        JsonNode car = agent.call("list_vehicles", Map.of()).get(0);
        JsonNode upcoming = agent.call("get_upcoming_dates", Map.of("days", 60));

        JsonNode breakdown = agent.call("list_insurance_policies", Map.of()).get(0);
        assertThat(car.get("motDueSource").asText()).isEqualTo("ESTIMATED");
        assertThat(car.get("motDueBasis").asText()).isEqualTo("test booked 26 Jun 2026, plus one year");
        assertThat(car.get("roadTaxDueSource").asText()).isEqualTo("EMAIL");
        assertThat(car.get("lastService").get("garage").asText()).isEqualTo("Kwik Fit");
        assertThat(car.get("finance").get("lender").asText()).isEqualTo("VW Finance");
        assertThat(car.at("/finance/excessPerKm").decimalValue()).isEqualByComparingTo("0.08");
        assertThat(breakdown.get("helpPhone").asText()).isEqualTo("0333 2000 999");
        assertThat(breakdown.get("helpPhoneSource").asText()).isEqualTo("EMAIL");
        assertThat(breakdown.at("/breakdownCover/atHome").asBoolean()).isFalse();
        assertThat(upcoming.findValuesAsText("title"))
                .containsExactly("VW Golf MOT", "VW Golf road tax", "VW Golf finance ends");
        assertThat(upcoming.get(0).get("estimated").asBoolean()).isTrue();
        assertThat(upcoming.get(1).get("estimated").asBoolean()).isFalse();
    }

    @Test
    void aFailedPaymentIsATodoOnThePolicyThatTheSameEmailCannotAddAgain() {
        String golf = agent.call("save_vehicle", Map.of("name", "VW Golf")).get("id").asText();
        String cover = agent.call("save_insurance_policy", Map.of("kind", "CAR", "name", "Golf insurance",
                "vehicleId", golf, "renewalDate", LocalDate.now().plusDays(200).toString())).get("id").asText();
        Map<String, Object> unpaid = Map.of("title", "Pay the Aviva renewal", "kind", "PAYMENT", "policyId", cover,
                "sourceEmailId", "1:abc", "basis", "Aviva email, 22 Jul 2026");

        String todo = agent.call("add_todo", unpaid).get("id").asText();

        assertThat(agent.call("list_insurance_policies", Map.of()).at("/0/state/state").asText()).isEqualTo("PAYMENT_FAILED");
        assertThat(agent.call("list_vehicles", Map.of()).at("/0/statuses/insurance/state").asText()).isEqualTo("PAYMENT_FAILED");
        todos.done(household.getUuid(), java.util.UUID.fromString(todo), Actor.member(alex));
        assertThat(agent.call("add_todo", unpaid).get("closedBecause").asText()).isEqualTo("DONE");
        assertThat(agent.call("list_insurance_policies", Map.of()).at("/0/state/state").asText()).isEqualTo("OK");
        String membersTodo = todos.add(household.getUuid(), new TodoInput("Call Aviva", null, null, null, null,
                null, null, null, null, null), Actor.member(alex)).id().toString();
        assertThat(agent.callTool("close_todo", Map.of("id", membersTodo, "basis", "an email")).isError()).isTrue();
    }

    @Test
    void theAgentChangesAndClosesAMembersTodoOnlyWhileTheMemberAsks() {
        String todo = addMembersTodo("Call Aviva");
        Map<String, Object> change = Map.of("id", todo, "title", "Call Admiral", "assignee", "alex");
        Map<String, Object> close = Map.of("id", todo, "because", "NOT_NEEDED", "basis", "Alex said so");

        assertThat(agent.callTool("change_todo", change).isError()).as("nobody asks").isTrue();
        alexWaitsForAReply(ChatTask.DISCOVERY);
        assertThat(agent.callTool("change_todo", change).isError()).as("a task that the server started").isTrue();
        assertThat(agent.callTool("close_todo", close).isError()).as("a task that the server started").isTrue();

        alexWaitsForAReply(null);
        JsonNode changed = agent.call("change_todo", change);
        assertThat(changed.get("title").asText()).isEqualTo("Call Admiral");
        assertThat(changed.at("/assignee/name").asText()).isEqualTo("Alex");
        assertThat(agent.call("close_todo", close).get("closedBecause").asText()).isEqualTo("NOT_NEEDED");
    }

    @Test
    void theAgentChangesADatesTodoAtItsItem() {
        agent.call("save_vehicle", Map.of("name", "VW Golf", "motDue", LocalDate.now().plusDays(10).toString()));
        String mot = agent.call("list_todos", Map.of()).at("/0/id").asText();
        alexWaitsForAReply(null);

        assertThat(McpTestClient.textOf(agent.callTool("change_todo",
                Map.of("id", mot, "dueOn", LocalDate.now().plusDays(20).toString()))))
                .contains("Change the date of the car");
    }

    @Test
    void anUnknownAssigneeGivesTheAgentTheMembersNames() {
        String todo = addMembersTodo("Call Aviva");
        alexWaitsForAReply(null);

        assertThat(McpTestClient.textOf(agent.callTool("change_todo", Map.of("id", todo, "assignee", "Robin"))))
                .isEqualTo("assignee must be 'anyone' or one of: Alex.");
    }

    private String addMembersTodo(String title) {
        return todos.add(household.getUuid(), new TodoInput(title, null, null, null, null, null, null, null, null, null),
                Actor.member(alex)).id().toString();
    }

    private void alexWaitsForAReply(ChatTask task) {
        ChatConversation chat = new ChatConversation(alex, null, task);
        chat.addMemberMessage("Please change it");
        chat.addPendingAgentReply();
        conversations.save(chat);
    }

    @Test
    void theAgentCannotChangeADateThatAMemberSet() {
        vehicles.save(household.getUuid(), null, new VehicleInputBuilder().name("VW Golf").registration("AB12CDE")
                .motDue(LocalDate.of(2027, 6, 25)).build(), Actor.member(alex));

        CallToolResult changed = agent.callTool("save_vehicle",
                Map.of("name", "VW Golf", "registration", "AB12CDE", "motDue", "2027-07-01"));
        CallToolResult leftOut = agent.callTool("save_vehicle",
                Map.of("name", "VW Golf", "registration", "AB12CDE", "colour", "Blue"));

        assertThat(McpTestClient.textOf(changed)).startsWith("motDue was set by a member, so you cannot change it.");
        assertThat(leftOut.isError()).as(McpTestClient.textOf(leftOut)).isFalse();
        JsonNode car = agent.call("list_vehicles", Map.of()).get(0);
        assertThat(car.get("motDue").asText()).isEqualTo("2027-06-25");
        assertThat(car.get("motDueSource").asText()).isEqualTo("MEMBER");
        assertThat(car.get("colour").asText()).isEqualTo("Blue");
    }

    @Test
    void theAgentEmptiesAWrongDateByNameAndItsTodoCloses() {
        agent.call("save_vehicle", Map.of("name", "VW Golf", "registration", "AB12CDE", "colour", "Blue",
                "serviceDue", "2025-10-14", "serviceDueBasis", "Garage email, 16 Sep 2025"));
        assertThat(openTodoTitles()).containsExactly("Book a service");

        JsonNode car = agent.call("save_vehicle",
                Map.of("name", "VW Golf", "registration", "AB12CDE", "clear", List.of("serviceDue")));

        assertThat(car.get("serviceDue").isNull()).isTrue();
        assertThat(car.get("serviceDueSource").isNull()).isTrue();
        assertThat(car.get("serviceDueBasis").isNull()).isTrue();
        assertThat(car.at("/statuses/service/state").asText()).isEqualTo("UNKNOWN");
        assertThat(car.get("colour").asText()).as("a field that the agent leaves out").isEqualTo("Blue");
        assertThat(openTodoTitles()).isEmpty();
    }

    @Test
    void aDateThatTheAgentSendsAsNullKeepsItsValue() {
        agent.call("save_vehicle", Map.of("name", "VW Golf", "registration", "AB12CDE", "serviceDue", "2027-10-14"));
        Map<String, Object> withNull = new HashMap<>(Map.of("name", "VW Golf", "registration", "AB12CDE"));
        withNull.put("serviceDue", null);

        JsonNode car = agent.call("save_vehicle", withNull);

        assertThat(car.get("serviceDue").asText()).isEqualTo("2027-10-14");
    }

    @Test
    void theAgentCannotEmptyAMembersDateOrAnotherField() {
        vehicles.save(household.getUuid(), null, new VehicleInputBuilder().name("VW Golf").registration("AB12CDE")
                .motDue(LocalDate.of(2027, 6, 25)).build(), Actor.member(alex));

        CallToolResult membersDate = agent.callTool("save_vehicle",
                Map.of("name", "VW Golf", "registration", "AB12CDE", "clear", List.of("motDue")));
        CallToolResult notADate = agent.callTool("save_vehicle",
                Map.of("name", "VW Golf", "registration", "AB12CDE", "clear", List.of("notes")));

        assertThat(McpTestClient.textOf(membersDate)).startsWith("motDue was set by a member, so you cannot change it.");
        assertThat(notADate.isError()).isTrue();
        assertThat(agent.call("list_vehicles", Map.of()).get(0).get("motDue").asText()).isEqualTo("2027-06-25");
    }

    @Test
    void theAgentEmptiesTheDateOfAPolicyABillAndAHouseItem() {
        String date = LocalDate.now().plusDays(200).toString();
        List<DatedItem> items = List.of(
                new DatedItem("save_insurance_policy", "renewalDate", Map.of("kind", "HOME", "name", "Home insurance", "policyNumber", "P1")),
                new DatedItem("save_bill", "contractEndsOn", Map.of("kind", "BROADBAND", "name", "Broadband", "accountNumber", "B1")),
                new DatedItem("save_house_item", "dueOn", Map.of("kind", "CHECK", "name", "Boiler service")));

        for (DatedItem item : items) {
            agent.call(item.tool(), item.with(item.dateField(), date));

            JsonNode cleared = agent.call(item.tool(), item.with("clear", List.of(item.dateField())));

            assertThat(cleared.get(item.dateField()).isNull()).as(item.tool()).isTrue();
        }
    }

    private record DatedItem(String tool, String dateField, Map<String, Object> fields) {

        Map<String, Object> with(String field, Object value) {
            Map<String, Object> all = new HashMap<>(fields);
            all.put(field, value);
            return all;
        }
    }

    private List<String> openTodoTitles() {
        return StreamSupport.stream(agent.call("list_todos", Map.of()).spliterator(), false)
                .filter(todo -> todo.get("closedOn").isNull())
                .map(todo -> todo.get("title").asText())
                .toList();
    }

    @Test
    void theAgentReadsHestiasGuideForATopic() {
        JsonNode cars = agent.call("guide", Map.of("topic", "cars"));
        CallToolResult unknown = agent.callTool("guide", Map.of("topic", "boats"));

        assertThat(cars.get("text").asText()).startsWith("# Cars").contains("Yearly cycles");
        assertThat(agent.call("guide", Map.of("topic", "house-picture")).get("text").asText())
                .contains("hestia_street_view", "openai/gpt-image-1.5", "house: true");
        assertThat(unknown.isError()).isTrue();
        assertThat(McpTestClient.textOf(unknown)).contains("/topic", "cars", "car-picture");
    }

    @Test
    void theAgentCanSendNullForAnOptionalField() {
        Map<String, Object> notes = new HashMap<>(Map.of("type", "notes", "text", "Vet: Oak Vets"));
        notes.put("title", null);
        Map<String, Object> golf = new HashMap<>(Map.of("name", "VW Golf"));
        golf.put("registration", null);

        CallToolResult area = agent.callTool("create_area", Map.of("key", "pets", "name", "Pets", "icon", "paw",
                "purpose", "Pets.", "blocks", List.of(notes)));
        CallToolResult car = agent.callTool("save_vehicle", golf);

        assertThat(area.isError()).as(McpTestClient.textOf(area)).isFalse();
        assertThat(car.isError()).as(McpTestClient.textOf(car)).isFalse();
    }

    @Test
    void aBrokenRuleIsAToolErrorThatTheAgentCanRead() {
        CallToolResult builtInKey = agent.callTool("create_area",
                Map.of("key", "cars", "name", "Cars", "icon", "box", "purpose", "Cars."));
        CallToolResult unknownBlock = agent.callTool("create_area", Map.of("key", "pets", "name", "Pets", "icon", "paw",
                "purpose", "Pets.", "blocks", List.of(Map.of("type", "html", "text", "<b>hi</b>"))));
        CallToolResult missingArea = agent.callTool("update_area", Map.of("key", "garden", "name", "Garden"));

        assertThat(McpTestClient.textOf(builtInKey)).isEqualTo("'cars' is a built-in area. Use another key.");
        assertThat(unknownBlock.isError()).isTrue();
        assertThat(McpTestClient.textOf(missingArea)).isEqualTo("The household has no area 'garden'.");
    }

    // --- House and Bills

    @Test
    void theAgentFillsTheHouseButKeepsWhatAMemberWrote() {
        assertThat(agent.call("get_house", Map.of()).isNull()).isTrue();
        houses.save(household.getUuid(), objectMapper.convertValue(Map.of("address", "12 Example Street, Exampletown",
                "stopcock", "Under the kitchen sink"), HouseInput.class), Actor.member(alex));

        agent.call("save_house", Map.of("stopcock", "In the garage", "councilTaxBand", "E",
                "council", "Exampletown Council"));

        JsonNode house = agent.call("get_house", Map.of());
        assertThat(house.get("stopcock").asText()).isEqualTo("Under the kitchen sink");
        assertThat(house.get("address").asText()).isEqualTo("12 Example Street, Exampletown");
        assertThat(house.get("councilTaxBand").asText()).isEqualTo("E");
        assertThat(house.at("/lastChange/name").asText()).isEqualTo("Hestia");
    }

    @Test
    void theAgentSavesHouseItemsAndBillsAndSeesTheirDatesComingUp() {
        LocalDate today = LocalDate.now();
        agent.call("save_house_item", Map.of("kind", "APPLIANCE", "name", "Washing machine", "detail", "Bosch Serie 6",
                "dueOn", today.plusDays(40).toString(), "dueOnSource", "ESTIMATED",
                "dueOnBasis", "bought 3 Mar 2025, 2-year warranty"));
        agent.call("save_house_item", Map.of("kind", "CONTACT", "name", "Plumber", "phone", "07700 900123"));
        agent.call("save_bill", Map.of("kind", "ENERGY", "name", "Gas and electricity", "amount", 120,
                "frequency", "MONTHLY", "contractEndsOn", today.plusDays(50).toString(),
                "newAmount", 135, "newAmountFrom", today.plusDays(20).toString(),
                "newAmountBasis", "Octopus email, 16 Dec 2026"));

        JsonNode upcoming = agent.call("get_upcoming_dates", Map.of("days", 60));

        assertThat(upcoming.findValuesAsText("title")).containsExactly(
                "Gas and electricity price changes", "Washing machine warranty ends", "Gas and electricity contract ends");
        assertThat(upcoming.findValuesAsText("area")).containsExactly("bills", "house", "bills");
        assertThat(upcoming.get(1).get("estimated").asBoolean()).isTrue();
        assertThat(agent.call("list_house_items", Map.of()).at("/0/dueOnSource").asText()).isEqualTo("ESTIMATED");
        assertThat(agent.call("list_bills", Map.of()).at("/0/yearlyCost").decimalValue()).isEqualByComparingTo("1440");
    }

    @Test
    void aFailedBillPaymentIsATodoOnTheBillAndASuppliersReadingIsByTheProvider() {
        String energy = agent.call("save_bill", Map.of("kind", "ENERGY", "name", "Gas and electricity",
                "provider", "Octopus Energy", "accountNumber", "A-1234")).get("id").asText();

        agent.call("add_todo", Map.of("title", "Pay the Octopus bill", "kind", "PAYMENT", "billId", energy,
                "sourceEmailId", "1:def", "basis", "Octopus email, 2 Dec 2026"));
        JsonNode reading = agent.call("add_meter_reading", Map.of("billId", energy, "readOn", "2026-12-01",
                "electricityKwh", 10512, "supplierEstimate", true));

        assertThat(agent.call("list_bills", Map.of()).at("/0/state/state").asText()).isEqualTo("PAYMENT_FAILED");
        assertThat(reading.get("by").asText()).isEqualTo("Octopus Energy");
        assertThat(reading.get("supplierEstimate").asBoolean()).isTrue();
        assertThat(agent.call("list_meter_readings", Map.of("billId", energy)).findValuesAsText("id"))
                .containsExactly(reading.get("id").asText());
    }

    @Test
    void theAgentAsksAQuestionAndReadsTheMembersAnswer() {
        String id = agent.call("ask_member", Map.of(
                "topic", "meals.shop-day",
                "text", "Shall I suggest dinners before your Monday shop?",
                "evidence", "Based on your last 10 shops",
                "finding", "9 of your last 10 shops were on a Monday",
                "facts", List.of("Mon 14 Dec: Tesco collection"),
                "answers", List.of(Map.of("answer", "Yes", "then", "I will suggest dinners before each Monday."),
                        Map.of("answer", "No", "then", "I will suggest dinners only when you ask.")),
                "guess", "I assume that you shop on Monday.")).get("id").asText();
        questions.answer(alex, UUID.fromString(id), "We shop on Thursday");

        JsonNode answered = agent.call("list_questions", Map.of()).get(0);

        assertThat(answered.get("status").asText()).isEqualTo("ANSWERED");
        assertThat(answered.get("answer").asText()).isEqualTo("We shop on Thursday");
        assertThat(answered.get("decidedBy").asText()).isEqualTo("Alex");
    }

    @Test
    void theAgentCannotAskAQuestionWithNoFacts() {
        CallToolResult refused = agent.callTool("ask_member", Map.of("topic", "meals.shop-day", "text", "When do you shop?",
                "evidence", "A guess", "finding", "Nothing", "facts", List.of(), "guess", "Monday",
                "answers", List.of(Map.of("answer", "Monday", "then", "I will plan for Monday."),
                        Map.of("answer", "Friday", "then", "I will plan for Friday."))));

        assertThat(refused.isError()).isTrue();
        assertThat(McpTestClient.textOf(refused)).contains("facts is required");
    }
}
