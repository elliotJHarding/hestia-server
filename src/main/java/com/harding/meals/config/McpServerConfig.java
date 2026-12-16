package com.harding.meals.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.harding.meals.config.security.AgentAuthentication;
import com.harding.meals.service.mcp.McpToolSet;
import com.harding.meals.service.mcp.McpTools;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.jackson2.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessSyncServer;
import io.modelcontextprotocol.server.transport.HttpServletStatelessServerTransport;
import io.modelcontextprotocol.spec.McpSchema.ServerCapabilities;
import org.springframework.boot.web.servlet.ServletRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Map;

/**
 * The Hestia MCP server, for the household agent (OpenClaw). It is stateless Streamable HTTP
 * at /api/mcp. The agent security filter chain signs the agent in before a request gets here.
 */
@Configuration
public class McpServerConfig {

    static final String MCP_PATH = "/mcp";

    @Bean
    HttpServletStatelessServerTransport mcpTransport(ObjectMapper objectMapper) {
        return HttpServletStatelessServerTransport.builder()
                .jsonMapper(new JacksonMcpJsonMapper(objectMapper))
                .messageEndpoint(MCP_PATH)
                .contextExtractor(request -> McpTransportContext.create(
                        Map.of(McpTools.HOUSEHOLD_ID, signedInAgent().householdId())))
                .build();
    }

    @Bean
    ServletRegistrationBean<HttpServletStatelessServerTransport> mcpServlet(HttpServletStatelessServerTransport transport) {
        return new ServletRegistrationBean<>(transport, MCP_PATH);
    }

    @Bean(destroyMethod = "close")
    McpStatelessSyncServer mcpServer(HttpServletStatelessServerTransport transport, ObjectMapper objectMapper,
                                     List<McpToolSet> toolSets) {
        List<SyncToolSpecification> tools = toolSets.stream().flatMap(toolSet -> toolSet.tools().stream()).toList();
        return McpServer.sync(transport)
                .serverInfo("hestia", "0.1.0")
                .instructions("Hestia holds one household's data. Every tool reads or writes the household of your token only. "
                        + "Record tools write at once, with no approval; members see each change in the app.")
                .jsonMapper(new JacksonMcpJsonMapper(objectMapper))
                .capabilities(ServerCapabilities.builder().tools(false).build())
                .tools(tools)
                .build();
    }

    private static AgentAuthentication signedInAgent() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof AgentAuthentication agent) {
            return agent;
        }
        throw new IllegalStateException("An MCP request arrived without a signed-in agent");
    }
}
