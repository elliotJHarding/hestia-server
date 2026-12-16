package com.harding.meals.service.mcp;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import io.modelcontextprotocol.common.McpTransportContext;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import io.modelcontextprotocol.spec.McpSchema.CallToolResult;
import io.modelcontextprotocol.spec.McpSchema.Tool;
import io.modelcontextprotocol.spec.McpSchema.ToolAnnotations;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The read tools of the Hestia MCP server. Each tool reads the household of the agent token
 * that called it, and changes nothing.
 */
@Component
public class HouseholdReadTools {

    /** The key in the MCP transport context that holds the calling agent's household. */
    public static final String HOUSEHOLD_ID = "householdId";

    static final int MAX_CALENDAR_DAYS = 31;
    static final int MAX_PURCHASE_HISTORY_DAYS = 366;
    static final int DEFAULT_PURCHASE_HISTORY_DAYS = 56;

    private static final ToolAnnotations READ_ONLY = new ToolAnnotations(null, true, false, true, false, null);

    private final HouseholdReadService reads;
    private final ObjectMapper objectMapper;

    public HouseholdReadTools(HouseholdReadService reads, ObjectMapper objectMapper) {
        this.reads = reads;
        this.objectMapper = objectMapper;
    }

    public List<SyncToolSpecification> all() {
        return List.of(
                tool("get_week",
                        "The household's meal plan for one week, Monday to Sunday: each day's planned meals and day notes. "
                                + "A meal with no mealId is free text that a member typed.",
                        dateProperty("date", "Any date in the week, ISO format. Default: today."),
                        (household, args) -> reads.week(household, args.date("date", today()))),
                tool("list_meals",
                        "The household's meal library: each meal's effort, servings, tags, ingredient names, "
                                + "and the last day it was planned (lastPlanned, null if never).",
                        Map.of(),
                        (household, args) -> reads.meals(household, today())),
                tool("get_purchase_history",
                        "The household's grocery orders since a date, newest first, with each item, its price "
                                + "and whether it is a non-food item. At most %d days back."
                                .formatted(MAX_PURCHASE_HISTORY_DAYS),
                        dateProperty("since", "First order date, ISO format. Default: %d days ago."
                                .formatted(DEFAULT_PURCHASE_HISTORY_DAYS)),
                        (household, args) -> reads.purchases(household, purchasesSince(args))),
                tool("get_calendar_events",
                        "Events from the calendars that each household member chose, merged. An event in two "
                                + "members' calendars shows once, with both members. At most %d days."
                                .formatted(MAX_CALENDAR_DAYS),
                        Map.of(
                                "from", Map.of("type", "string", "format", "date",
                                        "description", "First day, ISO format. Default: today."),
                                "to", Map.of("type", "string", "format", "date",
                                        "description", "Last day, ISO format. Default: 6 days after from.")),
                        (household, args) -> {
                            LocalDate from = args.date("from", today());
                            LocalDate to = args.date("to", from.plusDays(6));
                            requireRange(from, to, MAX_CALENDAR_DAYS);
                            return reads.calendar(household, from, to);
                        }));
    }

    private LocalDate purchasesSince(Arguments args) {
        LocalDate since = args.date("since", today().minusDays(DEFAULT_PURCHASE_HISTORY_DAYS));
        requireRange(since, today(), MAX_PURCHASE_HISTORY_DAYS);
        return since;
    }

    private static void requireRange(LocalDate from, LocalDate to, int maxDays) {
        if (to.isBefore(from)) {
            throw new IllegalArgumentException("The end date %s is before the start date %s.".formatted(to, from));
        }
        if (ChronoUnit.DAYS.between(from, to) + 1 > maxDays) {
            throw new IllegalArgumentException("The range %s to %s is more than %d days.".formatted(from, to, maxDays));
        }
    }

    private static LocalDate today() {
        return LocalDate.now();
    }

    @FunctionalInterface
    private interface Read {
        Object apply(UUID householdId, Arguments args);
    }

    private SyncToolSpecification tool(String name, String description, Map<String, Object> properties, Read read) {
        Tool tool = Tool.builder()
                .name(name)
                .description(description)
                .inputSchema(Map.of("type", "object", "properties", properties, "additionalProperties", false))
                .annotations(READ_ONLY)
                .build();
        return new SyncToolSpecification(tool, (context, request) -> call(read, context, request));
    }

    private CallToolResult call(Read read, McpTransportContext context, CallToolRequest request) {
        UUID household = (UUID) context.get(HOUSEHOLD_ID);
        if (household == null) {
            // The security filter chain lets no request in without an agent token, so this is a server fault.
            throw new IllegalStateException("The MCP request has no household");
        }
        try {
            Object result = read.apply(household, new Arguments(request.arguments()));
            return CallToolResult.builder().addTextContent(objectMapper.writeValueAsString(result)).build();
        } catch (IllegalArgumentException e) {
            return CallToolResult.builder().addTextContent(e.getMessage()).isError(true).build();
        } catch (JsonProcessingException e) {
            throw new IllegalStateException("Could not write the result of " + request.name(), e);
        }
    }

    private static Map<String, Object> dateProperty(String name, String description) {
        return Map.of(name, Map.of("type", "string", "format", "date", "description", description));
    }

    private record Arguments(Map<String, Object> values) {

        LocalDate date(String name, LocalDate defaultDate) {
            Object value = values == null ? null : values.get(name);
            if (value == null || value.toString().isBlank()) {
                return defaultDate;
            }
            try {
                return LocalDate.parse(value.toString());
            } catch (DateTimeParseException e) {
                throw new IllegalArgumentException("%s must be an ISO date like 2026-12-16, not '%s'.".formatted(name, value));
            }
        }
    }
}
