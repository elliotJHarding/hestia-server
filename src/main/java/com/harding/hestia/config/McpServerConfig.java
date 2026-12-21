package com.harding.hestia.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.harding.hestia.config.security.AgentAuthentication;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.service.mcp.McpToolSet;
import com.harding.hestia.service.mcp.McpTools;
import com.harding.hestia.service.mcp.AgentGuides;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.json.jackson2.JacksonMcpJsonMapper;
import io.modelcontextprotocol.server.McpServer;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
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
 * The Hestia MCP servers, for the household agent (OpenClaw). Each is stateless Streamable HTTP:
 * /api/mcp for the main token and /api/mcp/reader for the reader token. Each offers only the tools of
 * its token class, and the agent security filter chain lets only that class in.
 */
@Configuration
public class McpServerConfig {

    public static final String MAIN_PATH = "/mcp";
    public static final String READER_PATH = "/mcp/reader";

    /** The reader agent gets these. The main agent gets Hestia's core guide. */
    private static final String READER_INSTRUCTIONS = "Hestia holds one household's data. Every tool reads or writes the "
            + "household of your token only. Record tools write at once, with no approval; members see each change in the app.";

    @Bean
    HttpServletStatelessServerTransport mainMcpTransport(ObjectMapper objectMapper) {
        return transport(MAIN_PATH, objectMapper);
    }

    @Bean
    HttpServletStatelessServerTransport readerMcpTransport(ObjectMapper objectMapper) {
        return transport(READER_PATH, objectMapper);
    }

    @Bean
    ServletRegistrationBean<HttpServletStatelessServerTransport> mainMcpServlet(HttpServletStatelessServerTransport mainMcpTransport) {
        return servlet("mainMcp", mainMcpTransport, MAIN_PATH);
    }

    @Bean
    ServletRegistrationBean<HttpServletStatelessServerTransport> readerMcpServlet(HttpServletStatelessServerTransport readerMcpTransport) {
        return servlet("readerMcp", readerMcpTransport, READER_PATH);
    }

    @Bean(destroyMethod = "close")
    McpStatelessSyncServer mainMcpServer(HttpServletStatelessServerTransport mainMcpTransport, ObjectMapper objectMapper,
                                         List<McpToolSet> toolSets, AgentGuides guides) {
        return server(mainMcpTransport, objectMapper, guides.core(), toolsOf(toolSets, AgentTokenClass.MAIN));
    }

    @Bean(destroyMethod = "close")
    McpStatelessSyncServer readerMcpServer(HttpServletStatelessServerTransport readerMcpTransport, ObjectMapper objectMapper,
                                           List<McpToolSet> toolSets) {
        return server(readerMcpTransport, objectMapper, READER_INSTRUCTIONS, toolsOf(toolSets, AgentTokenClass.READER));
    }

    private static HttpServletStatelessServerTransport transport(String path, ObjectMapper objectMapper) {
        return HttpServletStatelessServerTransport.builder()
                .jsonMapper(new JacksonMcpJsonMapper(objectMapper))
                .messageEndpoint(path)
                .contextExtractor(request -> McpTransportContext.create(Map.of(McpTools.CALLER, signedInAgent())))
                .build();
    }

    private static ServletRegistrationBean<HttpServletStatelessServerTransport> servlet(
            String name, HttpServletStatelessServerTransport transport, String path) {
        ServletRegistrationBean<HttpServletStatelessServerTransport> registration = new ServletRegistrationBean<>(transport, path);
        registration.setName(name);
        return registration;
    }

    private static List<SyncToolSpecification> toolsOf(List<McpToolSet> toolSets, AgentTokenClass tokenClass) {
        return toolSets.stream().flatMap(toolSet -> toolSet.tools(tokenClass).stream()).toList();
    }

    private static McpStatelessSyncServer server(HttpServletStatelessServerTransport transport, ObjectMapper objectMapper,
                                                 String instructions, List<SyncToolSpecification> tools) {
        return McpServer.sync(transport)
                .serverInfo("hestia", "0.1.0")
                .instructions(instructions)
                .jsonMapper(new JacksonMcpJsonMapper(objectMapper))
                .capabilities(ServerCapabilities.builder().tools(false).build())
                .tools(tools)
                .build();
    }

    private static McpTools.Caller signedInAgent() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication instanceof AgentAuthentication agent) {
            return new McpTools.Caller(agent.householdId(), agent.tokenId());
        }
        throw new IllegalStateException("An MCP request arrived without a signed-in agent");
    }
}
