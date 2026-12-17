package com.harding.meals.service.mcp;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;
import com.harding.meals.service.mail.MailLimitReachedException;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Makes the Hestia MCP tools. Each tool runs for the household of the agent token that called it,
 * returns its result as JSON, and gives a bad argument or a missing item back as a tool error.
 */
@Component
public class McpTools {

    /** The key in the MCP transport context that holds the calling agent. */
    public static final String CALLER = "caller";

    /** The agent token that called a tool, and its household. */
    public record Caller(UUID householdId, UUID tokenId) {
    }

    private static final ToolAnnotations READ = new ToolAnnotations(null, true, false, true, false, null);
    /** A record tool writes at once, with no approval, but never deletes. */
    private static final ToolAnnotations RECORD = new ToolAnnotations(null, false, false, false, false, null);

    @FunctionalInterface
    public interface Handler {
        Object apply(UUID householdId, ToolArguments args);
    }

    /** For a tool that must know which token called it, for example to log the call. */
    @FunctionalInterface
    public interface CallerHandler {
        Object apply(Caller caller, ToolArguments args);
    }

    private final ObjectMapper objectMapper;

    public McpTools(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /** A tool that changes nothing. */
    public SyncToolSpecification read(String name, String description, Map<String, Object> properties, Handler handler) {
        return tool(name, description, McpSchemas.object(properties, List.of()), READ, asCallerHandler(handler));
    }

    /** A tool that changes no household data, but needs the calling token. */
    public SyncToolSpecification read(String name, String description, Map<String, Object> properties,
                                      List<String> required, CallerHandler handler) {
        return tool(name, description, McpSchemas.object(properties, required), READ, handler);
    }

    /** A tool that writes household data directly, with no approval. */
    public SyncToolSpecification record(String name, String description, Map<String, Object> properties,
                                        List<String> required, Handler handler) {
        return tool(name, description, McpSchemas.object(properties, required), RECORD, asCallerHandler(handler));
    }

    private static CallerHandler asCallerHandler(Handler handler) {
        return (caller, args) -> handler.apply(caller.householdId(), args);
    }

    private SyncToolSpecification tool(String name, String description, Map<String, Object> inputSchema,
                                       ToolAnnotations annotations, CallerHandler handler) {
        Tool tool = Tool.builder()
                .name(name)
                .description(description)
                .inputSchema(inputSchema)
                .annotations(annotations)
                .build();
        return new SyncToolSpecification(tool, (context, request) -> call(handler, context, request));
    }

    private CallToolResult call(CallerHandler handler, McpTransportContext context, CallToolRequest request) {
        Caller caller = (Caller) context.get(CALLER);
        if (caller == null) {
            // The security filter chain lets no request in without an agent token, so this is a server fault.
            throw new IllegalStateException("The MCP request has no calling agent");
        }
        try {
            Object result = handler.apply(caller, new ToolArguments(request.arguments(), objectMapper));
            return CallToolResult.builder().addTextContent(objectMapper.writeValueAsString(result)).build();
        } catch (IllegalArgumentException | NoSuchElementException | MailLimitReachedException e) {
            return CallToolResult.builder().addTextContent(e.getMessage()).isError(true).build();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write the result of " + request.name(), e);
        }
    }
}
