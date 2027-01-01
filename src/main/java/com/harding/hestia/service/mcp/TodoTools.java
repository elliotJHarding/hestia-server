package com.harding.hestia.service.mcp;

import com.harding.hestia.dto.area.AreaDtos.AgentTodoChange;
import com.harding.hestia.dto.area.AreaDtos.AgentTodoInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.area.TodoKind;
import com.harding.hestia.service.area.TodoService;
import com.harding.hestia.service.chat.MemberRequests;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;

import static com.harding.hestia.service.mcp.McpSchemas.*;
import static java.util.Map.entry;

/**
 * The household's todos. The agent lists, adds and closes them, and changes one when a member asks in a chat.
 * It cannot delete a todo. With no member asking, it closes only the todos that it added.
 */
@Component
public class TodoTools implements McpToolSet {

    private final TodoService todos;
    private final McpTools mcpTools;
    private final MemberRequests memberRequests;

    public TodoTools(TodoService todos, McpTools mcpTools, MemberRequests memberRequests) {
        this.todos = todos;
        this.mcpTools = mcpTools;
        this.memberRequests = memberRequests;
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        // Members talk to the main agent only: the reader works from emails, and nobody asks it for a change.
        return tokenClass == AgentTokenClass.MAIN
                ? List.of(listTodos(), addTodo(), closeTodo(household -> memberRequests.askingMember(household).isPresent()), changeTodo(), prepareTodo())
                : List.of(listTodos(), addTodo(), closeTodo(household -> false));
    }

    private SyncToolSpecification listTodos() {
        return mcpTools.read("list_todos",
                "The household's todos: the open ones by due date, then those closed in the last 30 days. "
                        + "Hestia adds a todo by itself for each MOT, road tax, service, renewal, house check, "
                        + "warranty end and bill contract end that is near or past: do not add those.",
                Map.of(),
                (household, args) -> todos.list(household, LocalDate.now()));
    }

    private SyncToolSpecification addTodo() {
        return mcpTools.record("add_todo",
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
                        entry("tripId", id("The trip it is about, from list_trips.")),
                        entry("sourceEmailId", string("The id of the email that shows the need, from search_mail.")),
                        entry("basis", string("The sender and day of the email, like 'Aviva Zero email, 22 Jul 2026'."))),
                List.of("title", "kind"),
                (household, args) -> todos.addFromAgent(household, args.as(AgentTodoInput.class)));
    }

    private SyncToolSpecification closeTodo(Predicate<UUID> memberAsks) {
        return mcpTools.record("close_todo",
                "Closes a todo. When a member asks in a chat, you can close any todo. Otherwise close only one "
                        + "that you added, when a newer email shows that it is done, for example a payment "
                        + "confirmation.",
                Map.of("id", id("The todo's id from list_todos."),
                        "because", oneOf("DONE: somebody did it. NOT_NEEDED: the need is gone, or the todo was "
                                + "wrong. The default is DONE.", Todo.Closed.DONE, Todo.Closed.NOT_NEEDED),
                        "basis", string("What shows it, like 'Aviva Zero email, 3 Sep 2026' or 'Sam said so, 3 Sep 2026'.")),
                List.of("id", "basis"),
                (household, args) -> todos.closeFromAgent(household, args.uuid("id"), closedBecause(args),
                        args.string("basis"), memberAsks.test(household)));
    }

    private SyncToolSpecification changeTodo() {
        return mcpTools.record("change_todo",
                "Changes a todo when a member asks for it in a chat: its words, its date, or who does it. A field "
                        + "that you leave out stays. Works only while a member waits for your reply. For a "
                        + "todo with origin RULE, change the date of its car, policy, house item or bill instead.",
                Map.of("id", id("The todo's id from list_todos."),
                        "title", string("The new title: one short line that starts with a verb, at most 60 characters."),
                        "notes", string("The new notes, at most 2,000 characters. They replace the old notes, so "
                                + "keep what still matters."),
                        "dueOn", date("The new last day to do it."),
                        "amount", number("The new amount, in pounds."),
                        "assignee", string("The name of the member who does it, or 'anyone'.")),
                List.of("id"),
                (household, args) -> todos.changeFromAgent(household, args.uuid("id"),
                        args.as(AgentTodoChange.class, "id"),
                        memberRequests.askingMember(household).orElseThrow(() -> new IllegalArgumentException(
                                "No member asks for this now. Say what you found instead."))));
    }

    private SyncToolSpecification prepareTodo() {
        return mcpTools.record("prepare_todo",
                "Puts what you found or drafted on an open todo, so that a member can do it at once: the old and the new "
                        + "price, a reference, the words for a message. Any todo can have it. It replaces what you prepared "
                        + "before, and never the member's notes.",
                Map.of("id", id("The todo's id from list_todos."),
                        "prepared", string("The facts with their sources, or the draft, at most 2,000 characters. No links.")),
                List.of("id", "prepared"),
                (household, args) -> todos.prepare(household, args.uuid("id"), args.string("prepared")));
    }

    private static Todo.Closed closedBecause(ToolArguments args) {
        String because = args.string("because");
        try {
            return because == null ? Todo.Closed.DONE : Todo.Closed.valueOf(because);
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException("because must be DONE or NOT_NEEDED, not '%s'.".formatted(because));
        }
    }
}
