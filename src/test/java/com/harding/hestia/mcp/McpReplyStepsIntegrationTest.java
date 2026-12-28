package com.harding.hestia.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.AgentTokenRepository;
import com.harding.hestia.service.agent.A2aClient;
import com.harding.hestia.service.agent.A2aTask;
import com.harding.hestia.service.agent.AgentTokenService;
import com.harding.hestia.service.area.VehicleService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willAnswer;
import static org.mockito.BDDMockito.willThrow;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A member who waits for a reply sees the tool calls that the agent makes for it. The agent is an A2A mock
 * that calls the real MCP server over HTTP before it replies. Not transactional: the reply comes on another thread.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class McpReplyStepsIntegrationTest extends BaseControllerTest {

    private static final Duration REPLY_WAIT = Duration.ofSeconds(5);

    @MockitoBean
    private A2aClient a2aClient;

    @MockitoSpyBean
    private VehicleService vehicles;

    @Autowired
    private AgentTokenService agentTokenService;
    @Autowired
    private AgentTokenRepository agentTokenRepository;

    @Value("${server.servlet.context-path:}")
    private String contextPath;

    private AppUser sam;
    private AppUser robin;
    private McpTestClient samsAgent;
    private McpTestClient robinsAgent;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", createTestFamilyGroup("Harding"));
        robin = createTestUserWithFamily(uniqueEmail("robin"), "Robin", createTestFamilyGroup("Other"));
        samsAgent = agentOf(sam);
        robinsAgent = agentOf(robin);
    }

    @AfterEach
    void closeAgents() {
        samsAgent.close();
        robinsAgent.close();
        List.of(sam, robin).forEach(member -> agentTokenRepository.deleteAll(
                agentTokenRepository.findAllByHouseholdOrderByCreatedAt(member.getFamilyGroup())));
    }

    @Test
    void theReplyShowsTheToolCallsOfItsOwnHouseholdOnly() throws Exception {
        given(a2aClient.sendMessage(any(), any(), any(), any())).willAnswer(invocation -> {
            samsAgent.call("list_vehicles", Map.of());
            robinsAgent.call("list_areas", Map.of());
            return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", "You have no cars saved.");
        });
        UUID chat = startChat(sam);

        send(chat, sam, "When is the car's MOT?");

        JsonNode reply = awaitReply(chat, sam).path("messages").get(1);
        assertThat(reply.path("text").asText()).isEqualTo("You have no cars saved.");
        assertThat(reply.path("steps")).extracting(JsonNode::asText).containsExactly("Looked at your vehicles");
    }

    @Test
    void aPendingReplyShowsWhatHestiaDoesNow() throws Exception {
        UUID chat = startChat(sam);
        List<String> seen = new CopyOnWriteArrayList<>();
        willAnswer(invocation -> {
            seen.add(activityOf(chat));
            return invocation.callRealMethod();
        }).given(vehicles).list(any());
        given(a2aClient.sendMessage(any(), any(), any(), any())).willAnswer(invocation -> {
            seen.add(activityOf(chat));
            samsAgent.call("list_vehicles", Map.of());
            seen.add(activityOf(chat));
            return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", "You have no cars saved.");
        });

        send(chat, sam, "When is the car's MOT?");

        JsonNode reply = awaitReply(chat, sam).path("messages").get(1);
        assertThat(seen).containsExactly("Reading your message", "Looking at your vehicles", "Thinking");
        assertThat(reply.path("activity").isNull()).isTrue();
    }

    @Test
    void aToolCallThatFailsStopsShowing() throws Exception {
        UUID chat = startChat(sam);
        List<String> seen = new CopyOnWriteArrayList<>();
        willThrow(new IllegalArgumentException("No such car")).given(vehicles).list(any());
        given(a2aClient.sendMessage(any(), any(), any(), any())).willAnswer(invocation -> {
            assertThat(samsAgent.callTool("list_vehicles", Map.of()).isError()).isTrue();
            seen.add(activityOf(chat));
            return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", "I could not look.");
        });

        send(chat, sam, "When is the car's MOT?");

        awaitReply(chat, sam);
        assertThat(seen).containsExactly("Reading your message");
    }

    /** What the app shows under the flame at this moment. */
    private String activityOf(UUID chat) throws Exception {
        return conversation(chat, sam).path("messages").get(1).path("activity").asText();
    }

    private McpTestClient agentOf(AppUser member) {
        String secret = agentTokenService.issue(member, AgentTokenClass.MAIN).secret();
        return new McpTestClient("http://localhost:" + port, contextPath + "/mcp", secret, objectMapper);
    }

    private UUID startChat(AppUser member) throws Exception {
        String response = mockMvc.perform(authenticatedPost("/chat/conversations", member).content("{}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(objectMapper.readTree(response).path("id").asText());
    }

    private void send(UUID chat, AppUser member, String text) throws Exception {
        mockMvc.perform(authenticatedPost("/chat/conversations/" + chat + "/messages", member)
                        .content(toJson(Map.of("text", text))))
                .andExpect(status().isOk());
    }

    private JsonNode conversation(UUID chat, AppUser member) throws Exception {
        String body = mockMvc.perform(authenticatedGet("/chat/conversations/" + chat, member))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(body);
    }

    /** Polls the chat until no reply is pending, as the app does. */
    private JsonNode awaitReply(UUID chat, AppUser member) throws Exception {
        Instant deadline = Instant.now().plus(REPLY_WAIT);
        while (true) {
            JsonNode conversation = conversation(chat, member);
            if (!conversation.path("awaitingReply").asBoolean()) {
                return conversation;
            }
            assertThat(Instant.now()).as("the agent replied in time").isBefore(deadline);
            Thread.sleep(50);
        }
    }
}
