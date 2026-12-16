package com.harding.meals.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.meals.base.BaseControllerTest;
import com.harding.meals.entity.agent.AgentTokenClass;
import com.harding.meals.entity.user.AppUser;
import com.harding.meals.entity.user.FamilyGroup;
import com.harding.meals.repository.AgentTokenRepository;
import com.harding.meals.repository.CustomAreaRepository;
import com.harding.meals.repository.InsurancePolicyRepository;
import com.harding.meals.repository.VehicleRepository;
import com.harding.meals.service.agent.AgentTokenService;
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
    private InsurancePolicyRepository policyRepository;
    @Autowired
    private CustomAreaRepository areaRepository;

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
        policyRepository.deleteAll(policyRepository.findAllByHousehold(household));
        vehicleRepository.deleteAll(vehicleRepository.findAllByHouseholdOrderByName(household));
        areaRepository.deleteAll(areaRepository.findAllByHouseholdOrderByName(household));
        agentTokenRepository.deleteAll(agentTokenRepository.findAllByHouseholdOrderByCreatedAt(household));
        appUserRepository.delete(alex);
        familyGroupRepository.delete(household);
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
        assertThat(car.get("insuranceRenewal").asText()).isEqualTo(LocalDate.now().plusDays(40).toString());
        assertThat(upcoming.findValuesAsText("title")).containsExactly("VW Golf MOT", "Golf insurance renewal");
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
}
