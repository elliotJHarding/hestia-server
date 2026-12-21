package com.harding.hestia.service.mcp;

import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.service.calendar.HouseholdCalendarService;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;

import static com.harding.hestia.service.mcp.McpSchemas.date;

/** The Meals and Calendar read tools. Each reads the household of the calling agent token, and changes nothing. */
@Component
public class HouseholdReadTools implements McpToolSet {

    static final int MAX_CALENDAR_DAYS = 31;
    static final int MAX_PURCHASE_HISTORY_DAYS = 366;
    static final int DEFAULT_PURCHASE_HISTORY_DAYS = 56;

    private final HouseholdReadService reads;
    private final HouseholdCalendarService calendar;
    private final McpTools mcpTools;

    public HouseholdReadTools(HouseholdReadService reads, HouseholdCalendarService calendar, McpTools mcpTools) {
        this.reads = reads;
        this.calendar = calendar;
        this.mcpTools = mcpTools;
    }

    /** The main agent only: the reader agent sees no household data except what it records. */
    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        if (tokenClass != AgentTokenClass.MAIN) {
            return List.of();
        }
        return List.of(
                mcpTools.read("get_week",
                        "The household's meal plan for one week, Monday to Sunday: each day's planned meals and day notes. "
                                + "A meal with no mealId is free text that a member typed.",
                        Map.of("date", date("Any date in the week, ISO format. Default: today.")),
                        (household, args) -> reads.week(household, args.date("date", today()))),
                mcpTools.read("list_meals",
                        "The household's meal library: each meal's effort, servings, tags, ingredient names, "
                                + "and the last day it was planned (lastPlanned, null if never).",
                        Map.of(),
                        (household, args) -> reads.meals(household, today())),
                mcpTools.read("get_purchase_history",
                        "The household's grocery orders since a date, newest first, with each item, its price "
                                + "and whether it is a non-food item. At most %d days back."
                                .formatted(MAX_PURCHASE_HISTORY_DAYS),
                        Map.of("since", date("First order date, ISO format. Default: %d days ago."
                                .formatted(DEFAULT_PURCHASE_HISTORY_DAYS))),
                        (household, args) -> reads.purchases(household, purchasesSince(args))),
                mcpTools.read("get_calendar_events",
                        "Events from the calendars that each household member chose, merged. An event in two "
                                + "members' calendars shows once, with both members. At most %d days."
                                .formatted(MAX_CALENDAR_DAYS),
                        Map.of(
                                "from", date("First day, ISO format. Default: today."),
                                "to", date("Last day, ISO format. Default: 6 days after from.")),
                        (household, args) -> {
                            LocalDate from = args.date("from", today());
                            LocalDate to = args.date("to", from.plusDays(6));
                            requireRange(from, to, MAX_CALENDAR_DAYS);
                            return calendar.events(household, from, to);
                        }));
    }

    private LocalDate purchasesSince(ToolArguments args) {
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
}
