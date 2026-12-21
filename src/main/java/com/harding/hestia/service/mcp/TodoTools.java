package com.harding.hestia.service.mcp;

import com.harding.hestia.dto.area.AreaDtos.AgentTodoInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.area.TodoKind;
import com.harding.hestia.service.area.TodoService;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static com.harding.hestia.service.mcp.McpSchemas.*;
import static java.util.Map.entry;

/**
 * The household's todos. Both agents can list, add and close them: the reader agent finds needs in mail,
 * and the main agent hears about them in chats. Neither can delete a todo or close a member's todo.
 */
@Component
public class TodoTools implements McpToolSet {

    private final TodoService todos;
    private final McpTools mcpTools;

    public TodoTools(TodoService todos, McpTools mcpTools) {
        this.todos = todos;
        this.mcpTools = mcpTools;
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        return List.of(
                mcpTools.read("list_todos",
                        "The household's todos: the open ones by due date, then those closed in the last 30 days. "
                                + "Hestia adds a todo by itself for each MOT, road tax, service, renewal, house check, "
                                + "warranty end and bill contract end that is near or past: do not add those.",
                        Map.of(),
                        (household, args) -> todos.list(household, LocalDate.now())),
                mcpTools.record("add_todo",
                        "Adds a todo for something that a member must do or remember, which no field holds, in any "
                                + "part of household life: a failed payment, a fine, a recall, a form to return, an "
                                + "appointment to book, an invitation to answer. What happens at a time is a calendar event, not a todo. Link it to at most one item, or to none. If the same email already made a todo of "
                                + "this kind (for OTHER: of this kind and day), or an open todo has the same title and "
                                + "links, you get that todo back and nothing changes. The todo shows in the app at once.",
                        Map.ofEntries(
                                entry("title", string("What to do, as one short line that starts with a verb, at most "
                                        + "60 characters, like 'Pay the Aviva Zero renewal' or 'Pay the Camden parking fine'.")),
                                entry("notes", string("The details, at most 2,000 characters.")),
                                entry("kind", oneOf("PAYMENT: a payment to make. A PAYMENT todo on a policy or a bill "
                                        + "shows it as unpaid until it closes. METER_READING: a supplier asks for a "
                                        + "meter reading. FINE, ROAD_CHARGE, RECALL, REPAIR, or OTHER.",
                                        TodoKind.PAYMENT, TodoKind.METER_READING, TodoKind.FINE, TodoKind.ROAD_CHARGE,
                                        TodoKind.RECALL, TodoKind.REPAIR, TodoKind.OTHER)),
                                entry("dueOn", date("The deadline, if the email gives one.")),
                                entry("amount", number("The amount to pay, in pounds, if any.")),
                                entry("vehicleId", id("The car it is about, from list_vehicles.")),
                                entry("policyId", id("The policy it is about, from list_insurance_policies. For a failed "
                                        + "insurance payment, give the policy, not the car.")),
                                entry("houseItemId", id("The house item it is about, from list_house_items.")),
                                entry("billId", id("The bill it is about, from list_bills. For a failed bill payment "
                                        + "or a meter reading request, give the bill.")),
                                entry("sourceEmailId", string("The id of the email that shows the need, from search_mail.")),
                                entry("basis", string("The sender and day of the email, like 'Aviva Zero email, 22 Jul 2026'."))),
                        List.of("title", "kind"),
                        (household, args) -> todos.addFromAgent(household, args.as(AgentTodoInput.class))),
                mcpTools.record("close_todo",
                        "Closes a todo that you added, when a newer email shows that it is done, for example a "
                                + "payment confirmation. You cannot close a member's todo or one that Hestia added.",
                        Map.of("id", id("The todo's id from list_todos."),
                                "basis", string("The email that shows it is done, like 'Aviva Zero email, 3 Sep 2026'.")),
                        List.of("id", "basis"),
                        (household, args) -> todos.doneFromAgent(household, args.uuid("id"), args.string("basis"))));
    }
}
