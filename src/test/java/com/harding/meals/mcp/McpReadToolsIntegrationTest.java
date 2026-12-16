package com.harding.meals.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.meals.base.BaseControllerTest;
import com.harding.meals.dto.CalendarEventDto;
import com.harding.meals.entity.agent.AgentTokenClass;
import com.harding.meals.entity.meal.Meal;
import com.harding.meals.entity.plan.Plan;
import com.harding.meals.entity.plan.PlanMeal;
import com.harding.meals.entity.receipt.GroceryItem;
import com.harding.meals.entity.receipt.Receipt;
import com.harding.meals.entity.user.AppUser;
import com.harding.meals.entity.user.FamilyGroup;
import com.harding.meals.repository.AgentTokenRepository;
import com.harding.meals.repository.ReceiptRepository;
import com.harding.meals.service.agent.AgentTokenService;
import com.harding.meals.service.calendar.CalendarService;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import java.util.stream.StreamSupport;

import static com.harding.meals.util.TestDataBuilder.meal;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;

/**
 * The household agent's read tools, called through a real MCP client over HTTP, as OpenClaw calls them.
 * Not transactional: the MCP servlet reads on its own request thread, so each test makes its own households.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class McpReadToolsIntegrationTest extends BaseControllerTest {

    private static final LocalDate MONDAY = LocalDate.of(2026, 12, 14);

    @MockitoBean
    private CalendarService calendarService;

    @Autowired
    private AgentTokenService agentTokenService;

    @Autowired
    private ReceiptRepository receiptRepository;

    @Autowired
    private AgentTokenRepository agentTokenRepository;

    /** /api in production. The test properties set none. */
    @Value("${server.servlet.context-path:}")
    private String contextPath;

    private AppUser alex;
    private AppUser sam;
    private AppUser otherHouseholdMember;
    private McpSyncClient agent;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        FamilyGroup household = createTestFamilyGroup("Harding");
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", household);
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", household);
        otherHouseholdMember = createTestUserWithFamily(uniqueEmail("other"), "Other", createTestFamilyGroup("Other"));
        agent = connect(tokenOf(alex, AgentTokenClass.MAIN));
    }

    /** Other tests share the database and count its rows, so remove every row that this test made. */
    @AfterEach
    void disconnectAndRemoveHouseholds() {
        if (agent != null) {
            agent.close();
        }
        List<AppUser> members = List.of(alex, sam, otherHouseholdMember);
        List<Long> memberIds = members.stream().map(AppUser::getId).toList();
        planRepository.deleteAll(filter(planRepository.findAll(), plan -> memberIds.contains(plan.getUser().getId())));
        receiptRepository.deleteAll(filter(receiptRepository.findAll(), receipt -> memberIds.contains(receipt.getUser().getId())));
        members.forEach(member -> mealRepository.deleteAll(mealRepository.findByUser(member)));
        members.forEach(member -> agentTokenRepository.deleteAll(agentTokenRepository.findAllByHouseholdOrderByCreatedAt(member.getFamilyGroup())));
        appUserRepository.deleteAll(members);
        familyGroupRepository.deleteAll(members.stream().map(AppUser::getFamilyGroup).toList());
    }

    private static <T> List<T> filter(Iterable<T> rows, Predicate<T> keep) {
        return StreamSupport.stream(rows.spliterator(), false).filter(keep).toList();
    }

    @Test
    void theAgentSeesTheFourReadTools() {
        List<String> tools = agent.listTools().tools().stream().map(Tool::name).toList();

        assertThat(tools).containsExactlyInAnyOrder("get_week", "list_meals", "get_purchase_history", "get_calendar_events");
    }

    @Test
    void getWeekMergesEveryMembersPlanForTheWeekOfTheDate() {
        Meal curry = saveMeal(alex, "Thai green curry");
        savePlan(alex, MONDAY, "Swimming at 6", entry(curry));
        savePlan(sam, MONDAY.plusDays(2), null, freeText("Pizza night"));
        savePlan(alex, MONDAY.plusDays(7), null, freeText("Next week"));
        savePlan(otherHouseholdMember, MONDAY, null, freeText("Not ours"));

        JsonNode week = call("get_week", Map.of("date", MONDAY.plusDays(3).toString()));

        assertThat(week.get("start").asText()).isEqualTo("2026-12-14");
        assertThat(week.get("days")).hasSize(7);
        JsonNode monday = week.get("days").get(0);
        assertThat(monday.get("meals")).hasSize(1);
        assertThat(monday.at("/meals/0/name").asText()).isEqualTo("Thai green curry");
        assertThat(monday.at("/meals/0/mealId").asLong()).isEqualTo(curry.getId());
        assertThat(monday.at("/meals/0/plannedBy").asText()).isEqualTo("Alex");
        assertThat(monday.at("/notes/0/text").asText()).isEqualTo("Swimming at 6");
        JsonNode wednesday = week.get("days").get(2);
        assertThat(wednesday.at("/meals/0/name").asText()).isEqualTo("Pizza night");
        assertThat(wednesday.at("/meals/0/mealId").isNull()).isTrue();
        assertThat(wednesday.at("/meals/0/plannedBy").asText()).isEqualTo("Sam");
    }

    @Test
    void listMealsGivesTheLastDayEachMealWasPlannedUpToToday() {
        LocalDate today = LocalDate.now();
        Meal curry = saveMeal(alex, "Curry");
        Meal stew = saveMeal(sam, "Stew");
        saveMeal(otherHouseholdMember, "Not ours");
        savePlan(alex, today.minusDays(20), null, entry(curry));
        savePlan(sam, today.minusDays(3), null, entry(curry));
        savePlan(alex, today.plusDays(2), null, entry(stew));

        JsonNode meals = call("list_meals", Map.of());

        assertThat(meals.findValuesAsText("name")).containsExactly("Curry", "Stew");
        assertThat(meals.at("/0/lastPlanned").asText()).isEqualTo(today.minusDays(3).toString());
        assertThat(meals.at("/1/lastPlanned").isNull()).as("a meal planned only in the future").isTrue();
    }

    @Test
    void getPurchaseHistoryGivesTheHouseholdsOrdersSinceTheDate() {
        LocalDate today = LocalDate.now();
        saveOrder(alex, today.minusDays(3), "ORDER-NEW", item("Semi skimmed milk", false), item("Washing up liquid", true));
        saveOrder(sam, today.minusDays(40), "ORDER-OLD", item("Bread", false));
        saveOrder(otherHouseholdMember, today.minusDays(3), "NOT-OURS", item("Eggs", false));

        JsonNode history = call("get_purchase_history", Map.of("since", today.minusDays(30).toString()));

        assertThat(history.get("orders").findValuesAsText("orderReference")).containsExactly("ORDER-NEW");
        assertThat(history.at("/orders/0/items/1/name").asText()).isEqualTo("Washing up liquid");
        assertThat(history.at("/orders/0/items/1/nonFood").asBoolean()).isTrue();
    }

    @Test
    void getCalendarEventsShowsASharedEventOnceAndNamesMembersWithNoCalendar() throws Exception {
        OffsetDateTime parentsEvening = OffsetDateTime.of(2026, 12, 15, 18, 0, 0, 0, ZoneOffset.UTC);
        OffsetDateTime football = OffsetDateTime.of(2026, 12, 16, 17, 0, 0, 0, ZoneOffset.UTC);
        memberCalendarHas(alex, event("Parents evening", parentsEvening), event("Football", football));
        memberCalendarHas(sam, event("Parents evening", parentsEvening));

        JsonNode calendar = call("get_calendar_events", Map.of("from", "2026-12-14", "to", "2026-12-20"));

        assertThat(calendar.get("events").findValuesAsText("title")).containsExactly("Parents evening", "Football");
        assertThat(texts(calendar.at("/events/0/members"))).containsExactly("Alex", "Sam");
        assertThat(texts(calendar.get("membersNotIncluded"))).isEmpty();
    }

    @Test
    void getCalendarEventsNamesAMemberWhoDidNotLinkGoogle() throws Exception {
        memberCalendarHas(alex, event("Football", OffsetDateTime.of(2026, 12, 16, 17, 0, 0, 0, ZoneOffset.UTC)));

        JsonNode calendar = call("get_calendar_events", Map.of("from", "2026-12-14"));

        assertThat(calendar.get("to").asText()).isEqualTo("2026-12-20");
        assertThat(texts(calendar.get("membersNotIncluded"))).containsExactly("Sam");
    }

    @Test
    void aBadArgumentIsAToolErrorThatTheAgentCanRead() {
        CallToolResult notADate = callTool("get_week", Map.of("date", "next tuesday"));
        CallToolResult tooLong = callTool("get_calendar_events", Map.of("from", "2026-12-01", "to", "2027-03-01"));

        assertThat(notADate.isError()).isTrue();
        assertThat(textOf(notADate)).isEqualTo("date must be an ISO date like 2026-12-16, not 'next tuesday'.");
        assertThat(tooLong.isError()).isTrue();
        assertThat(textOf(tooLong)).isEqualTo("The range 2026-12-01 to 2027-03-01 is more than 31 days.");
    }

    @Test
    void theEndpointRefusesARequestWithNoKnownMainToken() throws Exception {
        String readerToken = tokenOf(alex, AgentTokenClass.READER);

        assertThat(statusOfToolList(null)).isEqualTo(401);
        assertThat(statusOfToolList("hst_not-a-token")).isEqualTo(401);
        assertThat(statusOfToolList(readerToken)).isEqualTo(403);
    }

    @Test
    void aRevokedTokenNoLongerWorks() throws Exception {
        var issued = agentTokenService.issue(alex, AgentTokenClass.MAIN);
        assertThat(statusOfToolList(issued.secret())).isEqualTo(200);

        agentTokenService.revoke(sam, issued.token().getId());

        assertThat(statusOfToolList(issued.secret())).isEqualTo(401);
    }

    // --- MCP calls

    private McpSyncClient connect(String token) {
        McpSyncClient client = McpClient.sync(HttpClientStreamableHttpTransport.builder("http://localhost:" + port)
                        .endpoint(mcpPath())
                        .requestBuilder(HttpRequest.newBuilder().header("Authorization", "Bearer " + token))
                        .build())
                .build();
        client.initialize();
        return client;
    }

    private String mcpPath() {
        return contextPath + "/mcp";
    }

    private JsonNode call(String tool, Map<String, Object> arguments) {
        CallToolResult result = callTool(tool, arguments);
        assertThat(result.isError()).as(textOf(result)).isNotEqualTo(true);
        try {
            return objectMapper.readTree(textOf(result));
        } catch (Exception e) {
            throw new AssertionError("The result of %s is not JSON: %s".formatted(tool, textOf(result)), e);
        }
    }

    private CallToolResult callTool(String tool, Map<String, Object> arguments) {
        return agent.callTool(new CallToolRequest(tool, arguments));
    }

    private static String textOf(CallToolResult result) {
        return ((TextContent) result.content().get(0)).text();
    }

    /** A JSON-RPC tools/list request with no MCP client, to read the HTTP status. */
    private int statusOfToolList(String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create("http://localhost:" + port + mcpPath()))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}"));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    // --- household data

    private String tokenOf(AppUser member, AgentTokenClass tokenClass) {
        return agentTokenService.issue(member, tokenClass).secret();
    }

    private Meal saveMeal(AppUser owner, String name) {
        return mealRepository.save(meal().name(name).user(owner).build());
    }

    private void savePlan(AppUser member, LocalDate date, String note, PlanMeal entry) {
        Plan plan = new Plan();
        plan.setDate(date);
        plan.setUser(member);
        plan.setNote(note);
        entry.setPlan(plan);
        plan.setPlanMeals(new ArrayList<>(List.of(entry)));
        planRepository.save(plan);
    }

    private static PlanMeal entry(Meal meal) {
        PlanMeal entry = new PlanMeal();
        entry.setMeal(meal);
        entry.setRequiredServings(4);
        return entry;
    }

    private static PlanMeal freeText(String text) {
        PlanMeal entry = new PlanMeal();
        entry.setFreeText(text);
        return entry;
    }

    private void saveOrder(AppUser member, LocalDate orderDate, String orderReference, GroceryItem... items) {
        Receipt receipt = new Receipt(member, "raw");
        receipt.setOrderDate(orderDate);
        receipt.setOrderReference(orderReference);
        for (GroceryItem item : items) {
            item.setReceipt(receipt);
            receipt.getGroceryItems().add(item);
        }
        receiptRepository.save(receipt);
    }

    private static GroceryItem item(String name, boolean nonFood) {
        GroceryItem item = new GroceryItem();
        item.setRawName(name);
        item.setQuantity(1);
        item.setHousehold(nonFood);
        return item;
    }

    private void memberCalendarHas(AppUser member, CalendarEventDto... events) throws Exception {
        given(calendarService.isAuthorized(sameMember(member))).willReturn(true);
        given(calendarService.findAllEvents(sameMember(member), any(), any())).willReturn(List.of(events));
    }

    /** AppUser has no equals, and the server loads its own copy of each member. */
    private static AppUser sameMember(AppUser member) {
        return argThat(argument -> argument != null && member.getId().equals(argument.getId()));
    }

    private static CalendarEventDto event(String title, OffsetDateTime start) {
        return new CalendarEventDto().name(title).time(start).allDay(false);
    }

    private static List<String> texts(JsonNode array) {
        List<String> texts = new ArrayList<>();
        array.forEach(node -> texts.add(node.asText()));
        return texts;
    }
}
