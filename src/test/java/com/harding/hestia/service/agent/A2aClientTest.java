package com.harding.hestia.service.agent;

import com.harding.hestia.entity.agent.HouseholdAgent;
import com.harding.hestia.properties.AgentProperties;
import com.harding.hestia.repository.HouseholdAgentRepository;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** Each household's work reaches its own agent only. Both agents are paths on one local HTTP server. */
class A2aClientTest {

    private static final UUID HARDINGS = UUID.randomUUID();
    private static final UUID BROTHERS = UUID.randomUUID();
    private static final UUID STRANGERS = UUID.randomUUID();

    private final HouseholdAgentRepository agents = mock(HouseholdAgentRepository.class);
    private HttpServer server;
    /** Like "/hardings Bearer hardings-token". */
    private final List<String> calls = new CopyOnWriteArrayList<>();

    @BeforeEach
    void startAgents() throws Exception {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/", exchange -> {
            calls.add(exchange.getRequestURI().getPath() + " " + exchange.getRequestHeaders().getFirst("Authorization"));
            byte[] reply = """
                    {"result": {"task": {"id": "t1", "status": {"state": "TASK_STATE_COMPLETED"}}}}""".getBytes(UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, reply.length);
            exchange.getResponseBody().write(reply);
            exchange.close();
        });
        server.start();
    }

    @AfterEach
    void stopAgents() {
        server.stop(0);
    }

    @Test
    void eachHouseholdReachesItsOwnAgentWithThatAgentsToken() {
        connected(HARDINGS, "hardings");
        connected(BROTHERS, "brothers");
        A2aClient client = clientForLocalAgents();

        client.sendMessage(BROTHERS, "chat", "message", "Hello");
        client.getTask(HARDINGS, "t1");

        assertThat(calls).containsExactly("/brothers Bearer brothers-token", "/hardings Bearer hardings-token");
    }

    @Test
    void aHouseholdWithNoAgentReachesNobodyElses() {
        connected(HARDINGS, "hardings");
        A2aClient client = clientForLocalAgents();

        assertThatThrownBy(() -> client.sendMessage(STRANGERS, "chat", "message", "What is in the mail?"))
                .isInstanceOf(AgentUnavailableException.class);

        assertThat(calls).isEmpty();
    }

    /** The name of an agent can point into the server's own network after its checks have passed. */
    @Test
    void anAgentOnAPrivateAddressGetsNothing() {
        connected(HARDINGS, "hardings");
        A2aClient client = clientWith(new AgentProperties());

        assertThatThrownBy(() -> client.sendMessage(HARDINGS, "chat", "message", "Hello"))
                .isInstanceOf(IllegalArgumentException.class);

        assertThat(calls).isEmpty();
    }

    private void connected(UUID household, String name) {
        HouseholdAgent agent = new HouseholdAgent(null);
        agent.giveKeys(UUID.randomUUID(), name + "-token");
        agent.answersAt("http://localhost:%d/%s".formatted(server.getAddress().getPort(), name));
        given(agents.findConnected(household)).willReturn(Optional.of(agent));
    }

    private A2aClient clientForLocalAgents() {
        AgentProperties properties = new AgentProperties();
        properties.setAllowPrivateAddresses(true);
        return clientWith(properties);
    }

    private A2aClient clientWith(AgentProperties properties) {
        return new A2aClient(properties, new HouseholdAgents(agents),
                new PublicAddresses(properties, "https://hestia.test"), RestClient.builder());
    }
}
