package com.harding.hestia.service.mcp;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Content;
import io.modelcontextprotocol.spec.McpSchema.ImageContent;
import io.modelcontextprotocol.spec.McpSchema.TextContent;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;
import com.harding.hestia.service.agent.UnattendedWork;
import com.harding.hestia.service.calendar.CalendarRefusedException;
import com.harding.hestia.service.chat.ReplyActivity;
import com.harding.hestia.service.chat.ReplySteps;
import com.harding.hestia.service.mail.MailLimitReachedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;

import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.UUID;

/**
 * Makes the Hestia MCP tools. Each tool runs for the household of the agent token that called it,
 * returns its result as JSON, or as an image for a {@link Picture}, and gives a bad argument or a missing item back as a tool error.
 */
@Component
public class McpTools {

    private static final Logger log = LoggerFactory.getLogger(McpTools.class);

    /** The key in the MCP transport context that holds the calling agent. */
    public static final String CALLER = "caller";

    /** The agent token that called a tool, and its household. */
    public record Caller(UUID householdId, UUID tokenId) {
    }

    /** The result of a tool that shows the agent a picture. */
    public record Picture(byte[] jpeg) {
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
    private final ReplySteps replySteps;
    private final ReplyActivity replyActivity;
    private final UnattendedWork unattendedWork;

    public McpTools(ObjectMapper objectMapper, ReplySteps replySteps, ReplyActivity replyActivity,
                    UnattendedWork unattendedWork) {
        this.objectMapper = objectMapper;
        this.replySteps = replySteps;
        this.replyActivity = replyActivity;
        this.unattendedWork = unattendedWork;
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
            unattendedWork.refusal(caller.householdId(), request.name(), request.arguments()).ifPresent(why -> {
                throw new IllegalArgumentException(why);
            });
            ToolArguments args = new ToolArguments(request.arguments(), objectMapper);
            Object result = runVisibly(handler, caller, request.name(), args);
            return CallToolResult.builder().addContent(contentOf(result)).build();
        } catch (IllegalArgumentException | NoSuchElementException | MailLimitReachedException | CalendarRefusedException e) {
            return CallToolResult.builder().addTextContent(e.getMessage()).isError(true).build();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write the result of " + request.name(), e);
        }
    }

    private Content contentOf(Object result) throws JsonProcessingException {
        if (result instanceof Picture picture) {
            return ImageContent.builder(Base64.getEncoder().encodeToString(picture.jpeg()), MediaType.IMAGE_JPEG_VALUE).build();
        }
        return TextContent.builder(objectMapper.writeValueAsString(result)).build();
    }

    /** A member who waits for a reply sees the tool call while it runs, and then what it did. */
    private Object runVisibly(CallerHandler handler, Caller caller, String tool, ToolArguments args) {
        if (unattendedWork.isRunning(caller.householdId())) {
            // The call can be the unattended work's, and the member must not see that as a part of their reply.
            return handler.apply(caller, args);
        }
        try (var running = replyActivity.show(caller.householdId(), ToolCallLabels.running(tool, args))) {
            Object result = handler.apply(caller, args);
            recordStep(caller, tool, args, result);
            return result;
        }
    }

    /** A fault here must never fail the tool call. */
    private void recordStep(Caller caller, String tool, ToolArguments args, Object result) {
        try {
            replySteps.record(caller.householdId(), ToolCallLabels.describe(tool, args, result));
        } catch (RuntimeException e) {
            log.warn("Could not record the {} call as a reply step", tool, e);
        }
    }
}
