package com.harding.hestia.service.mcp;

import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.service.agent.AgentConnections;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static com.harding.hestia.service.mcp.McpSchemas.string;

/** Proves, in Hestia's connection test, that the agent that answers messages is the one that has Hestia's tools. */
@Component
public class ConnectionTools implements McpToolSet {

    private final AgentConnections connections;
    private final McpTools mcpTools;

    public ConnectionTools(AgentConnections connections, McpTools mcpTools) {
        this.connections = connections;
        this.mcpTools = mcpTools;
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        if (tokenClass != AgentTokenClass.MAIN) {
            return List.of();
        }
        return List.of(mcpTools.read("confirm_connection",
                "Only for a connection test from Hestia, which gives you the code.",
                Map.of("code", string("The code in the test message.")),
                List.of("code"),
                (caller, args) -> {
                    connections.confirm(caller.householdId(), caller.tokenId(), args.string("code"));
                    return Map.of("confirmed", true);
                }));
    }
}
