package com.harding.hestia.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.util.TestAgents;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sam connects an agent that runs somewhere else. The agent is a small HTTP server, which uses the real MCP server
 * over HTTP. Not transactional: the checks run on another thread.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
@TestPropertySource(properties = "hestia.agent.allow-private-addresses=true")
class AgentConnectionIntegrationTest extends BaseControllerTest {

    private static final Duration CHECKS_WAIT = Duration.ofSeconds(10);

    @Autowired
    private TestAgents agents;
    @Value("${server.servlet.context-path:}")
    private String contextPath;

    private AppUser sam;
    private FakeAgent agent;

    @BeforeEach
    void setUp() throws IOException {
        super.baseSetUp();
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", createTestFamilyGroup("Harding"));
        agents.mustConnect(sam.getFamilyGroup());
        agent = new FakeAgent();
    }

    @AfterEach
    void stopAgent() {
        agent.server.stop(0);
    }

    @Test
    void anAgentConnectsItselfWithThePairingCode() throws Exception {
        assertThat(connection().path("state").asText()).isEqualTo("NONE");
        String code = pairingCode();
        assertThat(connection().path("state").asText()).isEqualTo("WAITING");
        agent.takeKeys(code);
        assertThat(connection().path("state").asText()).isEqualTo("SETTING_UP");

        agent.sendAddress().andExpect(status().isOk());

        JsonNode connection = afterChecks();
        assertThat(connection.path("state").asText()).as(connection.toString()).isEqualTo("CONNECTED");
        assertThat(connection.path("checks")).extracting(check -> check.path("state").asText()).containsOnly("PASSED").hasSize(4);
        assertThatHestiaIsReady(true);
    }

    @Test
    void aMemberCanTypeTheAddress() throws Exception {
        agent.takeKeys(pairingCode());

        mockMvc.perform(authenticatedPut("/household/agent/address", sam).content(toJson(Map.of("url", agent.url()))))
                .andExpect(status().isOk());

        assertThat(afterChecks().path("state").asText()).isEqualTo("CONNECTED");
    }

    @Test
    void anAgentThatAnswersStrangersIsNotUsed() throws Exception {
        agent.asksForKey = false;

        assertThatChecksStopAt("KEY", "without a valid access key");
    }

    @Test
    void anAgentWithAnOpenControlPageIsNotUsed() throws Exception {
        agent.rootPage = "<title>OpenClaw Control</title>";

        assertThatChecksStopAt("CONTROL_PAGE", "control page is public");
    }

    @Test
    void anAgentThatDoesNotUseHestiasToolsIsNotUsed() throws Exception {
        agent.usesTools = false;

        assertThatChecksStopAt("REPLY", "couldn’t use Hestia’s tools");
    }

    @Test
    void anAgentThatStopsPassingIsNoLongerUsed() throws Exception {
        connect();
        assertThatHestiaIsReady(true);
        agent.asksForKey = false;

        mockMvc.perform(authenticatedPost("/household/agent/checks", sam)).andExpect(status().isOk());

        assertThat(afterChecks().path("state").asText()).isEqualTo("FAILED");
        assertThatHestiaIsReady(false);
    }

    @Test
    void aPairingCodeWorksOnce() throws Exception {
        String code = pairingCode();
        agent.takeKeys(code);

        askForKeys(code).andExpect(status().isNotFound());
        askForKeys("a-guess").andExpect(status().isNotFound());
    }

    @Test
    void newKeysEndTheOldOnes() throws Exception {
        connect();
        String oldToken = agent.toolsToken;
        String code = pairingCode();
        assertThatHestiaIsReady(true);

        agent.takeKeys(code);

        assertThatHestiaIsReady(false);
        assertThat(McpTestClient.statusOfToolList(toolsUrl(), oldToken)).isEqualTo(401);
        assertThat(McpTestClient.statusOfToolList(toolsUrl(), agent.toolsToken)).isEqualTo(200);
    }

    @Test
    void aDisconnectedAgentLosesHestiasTools() throws Exception {
        connect();

        mockMvc.perform(authenticatedDelete("/household/agent", sam)).andExpect(status().isNoContent());

        assertThat(connection().path("state").asText()).isEqualTo("NONE");
        assertThatHestiaIsReady(false);
        assertThat(McpTestClient.statusOfToolList(toolsUrl(), agent.toolsToken)).isEqualTo(401);
    }

    @Test
    void theInstructionsArePublicAndNameThisServer() throws Exception {
        mockMvc.perform(get("/agent-setup"))
                .andExpect(status().isOk())
                .andExpect(content().string(org.hamcrest.Matchers.containsString(
                        "https://hestia.elliotharding.dev" + contextPath + "/agent-setup/keys")))
                .andExpect(content().string(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("{{"))));
    }

    private void assertThatChecksStopAt(String check, String problem) throws Exception {
        connect();

        JsonNode connection = connection();
        assertThat(connection.path("state").asText()).isEqualTo("FAILED");
        assertThat(connection.path("problem").asText()).contains(problem);
        assertThat(connection.path("checks")).filteredOn(one -> one.path("state").asText().equals("FAILED"))
                .extracting(one -> one.path("check").asText()).containsExactly(check);
        assertThatHestiaIsReady(false);
    }

    private void assertThatHestiaIsReady(boolean ready) throws Exception {
        mockMvc.perform(authenticatedGet("/household", sam)).andExpect(jsonPath("$.agentReady").value(ready));
    }

    private void connect() throws Exception {
        agent.takeKeys(pairingCode());
        agent.sendAddress().andExpect(status().isOk());
        afterChecks();
    }

    private String pairingCode() throws Exception {
        JsonNode pairing = json(mockMvc.perform(authenticatedPost("/household/agent/pairing", sam)).andExpect(status().isCreated()));
        assertThat(pairing.path("message").asText()).contains(pairing.path("code").asText(), pairing.path("setupUrl").asText());
        return pairing.path("code").asText();
    }

    private ResultActions askForKeys(String code) throws Exception {
        return mockMvc.perform(post("/agent-setup/keys").contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("code", code))));
    }

    private JsonNode connection() throws Exception {
        return json(mockMvc.perform(authenticatedGet("/household/agent", sam)).andExpect(status().isOk()));
    }

    private JsonNode afterChecks() throws Exception {
        Instant deadline = Instant.now().plus(CHECKS_WAIT);
        JsonNode connection = connection();
        while (connection.path("state").asText().equals("CHECKING") && Instant.now().isBefore(deadline)) {
            Thread.sleep(50);
            connection = connection();
        }
        return connection;
    }

    private JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString(UTF_8));
    }

    private String toolsUrl() {
        return "http://localhost:" + port + contextPath + "/mcp";
    }

    /** An A2A agent that does what the setup guide says, unless a test makes it careless. */
    private class FakeAgent {

        private static final Pattern CODE = Pattern.compile("with the code ([0-9a-f-]{36})");

        private final HttpServer server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        private String toolsToken;
        private String hestiaKey;

        private volatile boolean asksForKey = true;
        private volatile boolean usesTools = true;
        private volatile String rootPage = "Nothing here";

        FakeAgent() throws IOException {
            server.setExecutor(Executors.newCachedThreadPool());
            server.createContext("/", exchange -> answer(exchange, 200, rootPage));
            server.createContext("/a2a/v1", this::onMessage);
            server.start();
        }

        String url() {
            return "http://localhost:" + server.getAddress().getPort() + "/a2a/v1";
        }

        void takeKeys(String code) throws Exception {
            JsonNode keys = json(askForKeys(code).andExpect(status().isOk()));
            toolsToken = keys.path("toolsToken").asText();
            hestiaKey = keys.path("hestiaKey").asText();
        }

        ResultActions sendAddress() throws Exception {
            MockHttpServletRequestBuilder request = put("/agent/address").header("Authorization", "Bearer " + toolsToken)
                    .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("url", url())));
            return mockMvc.perform(request);
        }

        private void onMessage(HttpExchange exchange) throws IOException {
            String message = new String(exchange.getRequestBody().readAllBytes(), UTF_8);
            List<String> authorization = exchange.getRequestHeaders().getOrDefault("Authorization", List.of());
            if (asksForKey && !authorization.equals(List.of("Bearer " + hestiaKey))) {
                answer(exchange, 401, "{\"error\":\"Unauthorized\"}");
                return;
            }
            Matcher code = CODE.matcher(message);
            if (!code.find()) {
                answer(exchange, 200, "{\"error\":{\"code\":-32001,\"message\":\"Task not found\"}}");
                return;
            }
            if (usesTools) {
                try (McpTestClient tools = new McpTestClient("http://localhost:" + port, contextPath + "/mcp", toolsToken, objectMapper)) {
                    tools.call("confirm_connection", Map.of("code", code.group(1)));
                }
            }
            answer(exchange, 200, "{\"result\":{\"task\":{\"id\":\"t1\",\"status\":{\"state\":\"TASK_STATE_COMPLETED\"}}}}");
        }

        private static void answer(HttpExchange exchange, int status, String body) throws IOException {
            byte[] bytes = body.getBytes(UTF_8);
            exchange.getResponseHeaders().add("Content-Type", body.startsWith("{") ? "application/json" : "text/html");
            exchange.sendResponseHeaders(status, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        }
    }
}
