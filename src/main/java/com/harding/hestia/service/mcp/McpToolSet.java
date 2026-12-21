package com.harding.hestia.service.mcp;

import com.harding.hestia.entity.agent.AgentTokenClass;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;

import java.util.List;

/**
 * A group of tools that the Hestia MCP servers offer. Each token class has its own MCP server, which offers
 * the tools of every tool set in the context for that class.
 */
public interface McpToolSet {

    /** The tools that an agent token of this class can see and call. */
    List<SyncToolSpecification> tools(AgentTokenClass tokenClass);
}
