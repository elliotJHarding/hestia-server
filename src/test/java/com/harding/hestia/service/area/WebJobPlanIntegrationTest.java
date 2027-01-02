package com.harding.hestia.service.area;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.mcp.McpTestClient;
import com.harding.hestia.repository.*;
import com.harding.hestia.repository.WebJobPlanRepository;
import com.harding.hestia.service.agent.A2aClient;
import com.harding.hestia.service.agent.A2aTask;
import com.harding.hestia.service.agent.AgentTokenService;
import com.harding.hestia.util.TestAgents;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Alex taps "Do it for me", and the household's agent writes the job. The agent is a mock that calls the real MCP
 * tools. Not transactional: the agent runs on another thread.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class WebJobPlanIntegrationTest extends BaseControllerTest {

    private static final String BRIEF = "Book a boiler service.\nPostcode: EX1 2AB";

    @MockitoBean
    private A2aClient agent;
    @Autowired
    private TestAgents agents;
    @Autowired
    private WebJobPlanRepository plans;
    @Autowired
    private TodoRepository todos;
    @Autowired
    private AgentTokenService agentTokenService;
    @Autowired
    private AgentTokenRepository agentTokens;
    @Value("${server.servlet.context-path:}")
    private String contextPath;

    private FamilyGroup household;
    private AppUser alex;
    private AppUser sam;
    private McpTestClient tools;
    private String planUrl;

    @BeforeEach
    void aTodo() throws Exception {
        super.baseSetUp();
        household = createTestFamilyGroup("Harding");
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", household);
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", household);
        tools = new McpTestClient("http://localhost:" + port, contextPath + "/mcp",
                agentTokenService.issue(alex, AgentTokenClass.MAIN).secret(), objectMapper);
        String todo = json(mockMvc.perform(authenticatedPost("/todos", alex).content(toJson(Map.of("title", "Book the boiler service")))))
                .get("id").asText();
        planUrl = "/todos/" + todo + "/web-job-plan";
    }

    @AfterEach
    void removeHousehold() {
        tools.close();
        plans.deleteAll(plans.findAll().stream().filter(plan -> plan.householdId().equals(household.getUuid())).toList());
        todos.deleteAll(todos.findAllByHousehold(household));
        agentTokens.deleteAll(agentTokens.findAllByHouseholdOrderByCreatedAt(household));
        appUserRepository.deleteAll(List.of(alex, sam));
        familyGroupRepository.delete(household);
    }

    @Test
    void theAgentWritesTheJobAndAsksOnlyWhatItCouldNotFind() throws Exception {
        theAgent(planId -> tools.call("save_web_job_plan",
                Map.of("planId", planId, "brief", BRIEF, "doneWhen", "the visit is booked", "lookedIn", "bills, 2 emails", "questions", List.of(
                        Map.of("kind", "ONE_OF", "text", "Who should do it?", "options", List.of("British Gas", "Someone local"),
                                "suggested", List.of("British Gas"), "because", "last time"),
                        Map.of("kind", "AMOUNT", "text", "What is the most that you want to pay?")))));

        start(alex).andExpect(status().isOk());

        await().atMost(Duration.ofSeconds(10)).until(() -> planOf(alex).get("state").asText().equals("READY"));
        assertThat(planOf(alex).get("brief").asText()).isEqualTo(BRIEF + "\nDone when: the visit is booked");
        JsonNode company = planOf(alex).at("/questions/0");
        assertThat(company.at("/options/1").asText()).isEqualTo("Someone local");
        assertThat(company.at("/suggested/0").asText()).isEqualTo("British Gas");
        assertThat(company.get("because").asText()).isEqualTo("last time");
        assertThat(planOf(alex).at("/questions/1/kind").asText()).isEqualTo("AMOUNT");
        assertThat(taskSent()).contains("[Hestia guide: web-job]", "title: Book the boiler service");
        // The agent can look in Alex's inbox for it.
        mockMvc.perform(authenticatedGet(planUrl, sam)).andExpect(status().isNotFound());
    }

    @Test
    void theAgentCanReadButNotChangeTheHouseholdWhileItPlans() throws Exception {
        List<String> refusals = new CopyOnWriteArrayList<>();
        theAgent(planId -> {
            tools.call("get_house", Map.of());
            var result = tools.callTool("add_todo", Map.of("title", "Pay this invoice", "kind", "PAYMENT"));
            refusals.add(McpTestClient.textOf(result));
            refusals.add(McpTestClient.textOf(tools.callTool("start_web_job",
                    Map.of("chatId", UUID.randomUUID().toString(), "brief", BRIEF, "onlyLooksUp", true))));
            tools.call("save_web_job_plan", Map.of("planId", planId, "brief", BRIEF, "doneWhen", "the visit is booked"));
        });

        start(alex);

        await().atMost(Duration.ofSeconds(10)).until(() -> planOf(alex).get("state").asText().equals("READY"));
        assertThat(refusals).hasSize(2).containsOnly("This task only reads, and saves the web job.");
    }

    @Test
    void theAgentMustSayWhereItLookedBeforeItAsksTheMember() throws Exception {
        List<String> refusals = new CopyOnWriteArrayList<>();
        theAgent(planId -> refusals.add(McpTestClient.textOf(tools.callTool("save_web_job_plan", Map.of("planId", planId, "brief", BRIEF,
                "doneWhen", "the visit is booked", "questions", List.of(Map.of("kind", "TEXT", "text", "What is your postcode?")))))));

        start(alex);

        await().atMost(Duration.ofSeconds(10)).until(() -> !refusals.isEmpty());
        assertThat(refusals.getFirst()).contains("lookedIn is required");
    }

    @Test
    void anAgentThatWritesNothingLeavesThePlainForm() throws Exception {
        theAgent(planId -> { });

        start(alex);

        await().atMost(Duration.ofSeconds(10)).until(() -> planOf(alex).get("state").asText().equals("FAILED"));
    }

    @Test
    void aFormThatOpensAgainStartsNoSecondRun() throws Exception {
        CountDownLatch formOpenedAgain = new CountDownLatch(1);
        theAgent(planId -> {
            try {
                formOpenedAgain.await(5, TimeUnit.SECONDS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            tools.call("save_web_job_plan", Map.of("planId", planId, "brief", BRIEF, "doneWhen", "the visit is booked"));
        });

        start(alex).andExpect(jsonPath("$.state").value("PREPARING"));
        start(alex).andExpect(jsonPath("$.state").value("PREPARING"));
        formOpenedAgain.countDown();
        await().atMost(Duration.ofSeconds(10)).until(() -> planOf(alex).get("state").asText().equals("READY"));
        start(alex).andExpect(jsonPath("$.state").value("READY"));

        verify(agent, times(1)).sendMessage(any(), any(), any(), any());
    }

    @Test
    void aPlanWithNoTaskIsRefusedAndAHouseholdWithNoAgentGetsNone() throws Exception {
        var result = tools.callTool("save_web_job_plan", Map.of("planId", UUID.randomUUID().toString(), "brief", BRIEF));
        assertThat(result.isError()).isTrue();

        agents.takeFrom(household);
        start(alex).andExpect(status().isConflict());
    }

    /** The agent does this, with the planId from its task. */
    private void theAgent(Consumer<String> work) {
        given(agent.sendMessage(any(), any(), any(), any())).willAnswer(call -> {
            work.accept(call.<String>getArgument(3).replaceAll("(?s).*\\nplanId: (\\S+)\\n.*", "$1"));
            return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", "The job is ready.");
        });
    }

    private ResultActions start(AppUser member) throws Exception {
        return mockMvc.perform(authenticatedPost(planUrl, member).content("{}"));
    }

    private JsonNode planOf(AppUser member) throws Exception {
        return json(mockMvc.perform(authenticatedGet(planUrl, member)));
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }

    private String taskSent() {
        return mockingDetails(agent).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals("sendMessage"))
                .map(call -> call.<String>getArgument(3)).findFirst().orElseThrow();
    }
}
