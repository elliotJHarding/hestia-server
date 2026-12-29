package com.harding.hestia.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.client.McpClient;
import io.modelcontextprotocol.client.McpSyncClient;
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.Tool;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** The household agent in a test: a real MCP client over HTTP, as OpenClaw calls the tools. */
public final class McpTestClient implements AutoCloseable {

    private final McpSyncClient client;
    private final ObjectMapper objectMapper;

    public McpTestClient(String baseUrl, String mcpPath, String token, ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        this.client = McpClient.sync(HttpClientStreamableHttpTransport.builder(baseUrl)
                        .endpoint(mcpPath)
                        .requestBuilder(HttpRequest.newBuilder().header("Authorization", "Bearer " + token))
                        .build())
                .build();
        client.initialize();
    }

    List<String> toolNames() {
        return client.listTools().tools().stream().map(Tool::name).toList();
    }

    /** Calls a tool that must succeed, and reads its JSON result. */
    public JsonNode call(String tool, Map<String, Object> arguments) {
        CallToolResult result = callTool(tool, arguments);
        assertThat(result.isError()).as(textOf(result)).isNotEqualTo(true);
        try {
            return objectMapper.readTree(textOf(result));
        } catch (Exception e) {
            throw new AssertionError("The result of %s is not JSON: %s".formatted(tool, textOf(result)), e);
        }
    }

    public CallToolResult callTool(String tool, Map<String, Object> arguments) {
        return client.callTool(new CallToolRequest(tool, arguments));
    }

    /** A JSON-RPC tools/list request with no MCP client, to read the HTTP status. A null token sends none. */
    static int statusOfToolList(String url, String token) throws Exception {
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(url))
                .header("Content-Type", "application/json")
                .header("Accept", "application/json, text/event-stream")
                .POST(HttpRequest.BodyPublishers.ofString("{\"jsonrpc\":\"2.0\",\"id\":1,\"method\":\"tools/list\"}"));
        if (token != null) {
            request.header("Authorization", "Bearer " + token);
        }
        return HttpClient.newHttpClient().send(request.build(), HttpResponse.BodyHandlers.discarding()).statusCode();
    }

    public static String textOf(CallToolResult result) {
        return ((TextContent) result.content().get(0)).text();
    }

    @Override
    public void close() {
        client.close();
    }
}
