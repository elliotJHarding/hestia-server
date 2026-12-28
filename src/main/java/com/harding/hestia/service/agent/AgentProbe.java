package com.harding.hestia.service.agent;

import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.HttpResponse.BodyHandlers;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;

/** Looks at an agent's address as a stranger does. It follows no redirect, and reads only the start of an answer. */
@Component
class AgentProbe {

    private static final Duration TIMEOUT = Duration.ofSeconds(15);
    private static final int ENOUGH_TO_KNOW_A_PAGE = 100_000;

    /** A question that changes nothing, about a task that does not exist. */
    private static final String HARMLESS_QUESTION = """
            {"jsonrpc":"2.0","id":"hestia-check","method":"GetTask","params":{"id":"hestia-check"}}""";

    private final PublicAddresses addresses;
    private final HttpClient http = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .followRedirects(HttpClient.Redirect.NEVER)
            .connectTimeout(TIMEOUT)
            .build();

    AgentProbe(PublicAddresses addresses) {
        this.addresses = addresses;
    }

    /** The HTTP status that the agent gives to a message with this key, or with none when it is null. */
    int statusWithKey(String a2aUrl, String key) throws IOException {
        HttpRequest.Builder request = HttpRequest.newBuilder(addresses.require(a2aUrl))
                .timeout(TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(HARMLESS_QUESTION));
        if (key != null) {
            request.header("Authorization", "Bearer " + key);
        }
        HttpResponse<InputStream> response = send(request.build());
        response.body().close();
        return response.statusCode();
    }

    /** OpenClaw serves its control page at the root of the same address when the whole gateway is open. */
    boolean showsControlPage(String a2aUrl) throws IOException {
        URI root = addresses.require(a2aUrl).resolve("/");
        HttpResponse<InputStream> response = send(HttpRequest.newBuilder(root).timeout(TIMEOUT).GET().build());
        try (InputStream body = response.body()) {
            String page = new String(body.readNBytes(ENOUGH_TO_KNOW_A_PAGE), StandardCharsets.UTF_8);
            return response.statusCode() / 100 == 2 && page.toLowerCase(Locale.ROOT).contains("openclaw");
        }
    }

    private HttpResponse<InputStream> send(HttpRequest request) throws IOException {
        try {
            return http.send(request, BodyHandlers.ofInputStream());
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IOException("Interrupted while the agent answered", e);
        }
    }
}
