package com.harding.hestia.service.agent;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.properties.AgentProperties;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.StreamSupport;

/**
 * Talks to each household's own agent as one A2A 1.0 peer, over JSON-RPC.
 * Text only: OpenClaw's A2A channel supports neither streaming nor files.
 */
@Service
public class A2aClient {

    private final AgentProperties properties;
    private final HouseholdAgents agents;
    private final PublicAddresses addresses;
    private final RestClient restClient;

    public A2aClient(AgentProperties properties, HouseholdAgents agents, PublicAddresses addresses,
                     RestClient.Builder restClientBuilder) {
        this.properties = properties;
        this.agents = agents;
        this.addresses = addresses;

        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(Duration.ofSeconds(10))
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        // SendMessage blocks until the reply or OpenClaw's own replyTimeoutMs (120 s by default).
        requestFactory.setReadTimeout(Duration.ofSeconds(properties.getReplyTimeoutSeconds()));

        this.restClient = restClientBuilder.requestFactory(requestFactory).build();
    }

    /**
     * Starts a task in the conversation that {@code contextId} names. A repeated
     * {@code messageId} returns the existing task, so a retry never starts a second turn.
     */
    public A2aTask sendMessage(UUID householdId, String contextId, String messageId, String text) {
        return sendMessageTo(agents.connectionOf(householdId), contextId, messageId, text);
    }

    public A2aTask getTask(UUID householdId, String taskId) {
        return getTaskFrom(agents.connectionOf(householdId), taskId);
    }

    /** For a connection that no household uses yet, because its checks still run. */
    A2aTask sendMessageTo(AgentConnection agent, String contextId, String messageId, String text) {
        Map<String, Object> message = Map.of(
                "messageId", messageId,
                "contextId", contextId,
                "role", "ROLE_USER",
                "parts", List.of(Map.of("text", text)));
        return call(agent, "SendMessage", Map.of("message", message));
    }

    A2aTask getTaskFrom(AgentConnection agent, String taskId) {
        return call(agent, "GetTask", Map.of("id", taskId));
    }

    private A2aTask call(AgentConnection agent, String method, Map<String, Object> params) {
        JsonNode response = restClient.post()
                .uri(addresses.require(agent.a2aUrl()))
                .contentType(MediaType.APPLICATION_JSON)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + agent.token())
                .headers(headers -> {
                    if (properties.getForwardedFor() != null && !properties.getForwardedFor().isBlank()) {
                        headers.set("X-Forwarded-For", properties.getForwardedFor());
                    }
                })
                .body(Map.of(
                        "jsonrpc", "2.0",
                        "id", UUID.randomUUID().toString(),
                        "method", method,
                        "params", params))
                .retrieve()
                .body(JsonNode.class);

        if (response == null) {
            throw new AgentUnavailableException("The agent sent an empty response to " + method + ".");
        }
        if (response.hasNonNull("error")) {
            throw new AgentUnavailableException("The agent refused " + method + ": " + response.path("error").path("message").asText());
        }

        // SendMessage wraps the task in result.task; GetTask returns it as result.
        JsonNode result = response.path("result");
        JsonNode task = result.has("task") ? result.path("task") : result;
        return new A2aTask(
                task.path("id").asText(null),
                task.path("status").path("state").asText(null),
                replyTextOf(task));
    }

    private static String replyTextOf(JsonNode task) {
        String text = StreamSupport.stream(task.path("artifacts").spliterator(), false)
                .flatMap(artifact -> StreamSupport.stream(artifact.path("parts").spliterator(), false))
                .map(part -> part.path("text").asText(""))
                .filter(partText -> !partText.isBlank())
                .collect(Collectors.joining("\n\n"));
        return text.isBlank() ? null : text;
    }
}
