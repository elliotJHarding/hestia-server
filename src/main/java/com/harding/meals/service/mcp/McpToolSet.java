package com.harding.meals.service.mcp;

import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;

import java.util.List;

/** A group of tools that the Hestia MCP server offers. The server offers every tool set in the context. */
public interface McpToolSet {

    List<SyncToolSpecification> tools();
}
