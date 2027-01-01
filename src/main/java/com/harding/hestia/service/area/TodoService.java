package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.AreaDtos.AgentTodoChange;
import com.harding.hestia.dto.area.AreaDtos.AgentTodoInput;
import com.harding.hestia.dto.area.AreaDtos.Assignee;
import com.harding.hestia.dto.area.AreaDtos.Source;
import com.harding.hestia.dto.area.AreaDtos.StatusView;
import com.harding.hestia.dto.area.AreaDtos.StatusView.State;
import com.harding.hestia.dto.area.AreaDtos.TodoInput;
import com.harding.hestia.dto.area.AreaDtos.TodoView;
import com.harding.hestia.entity.area.Bill;
import com.harding.hestia.entity.area.HouseItem;
import com.harding.hestia.entity.area.HouseItemKind;
import com.harding.hestia.entity.area.InsurancePolicy;
import com.harding.hestia.entity.area.LastChange;
import com.harding.hestia.entity.area.PolicyStatus;
import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.area.TodoKind;
import com.harding.hestia.entity.area.TodoOrigin;
import com.harding.hestia.entity.area.Vehicle;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.AppUserRepository;
import com.harding.hestia.repository.BillRepository;
import com.harding.hestia.repository.HouseItemRepository;
import com.harding.hestia.repository.InsurancePolicyRepository;
import com.harding.hestia.repository.TodoRepository;
import com.harding.hestia.repository.TripRepository;
import com.harding.hestia.repository.VehicleRepository;
import com.harding.hestia.service.push.PushNotifications;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static com.harding.hestia.service.area.Fields.notNegative;
import static com.harding.hestia.service.area.Fields.optional;
import static com.harding.hestia.service.area.Fields.optionalLong;
import static com.harding.hestia.service.area.Fields.required;
import static com.harding.hestia.service.area.Fields.requiredLong;

/**
 * The household's todos. Members add and close them in the app. The agent adds them from emails and chats.
 * Hestia's rules add one for each date that is near or past, and close it when the date moves on.
 */
@Service
public class TodoService {

    private static final Logger log = LoggerFactory.getLogger(TodoService.class);

    /** A closed todo shows in the list for this many days, so a member can open it again. */
    static final int CLOSED_SHOWN_DAYS = 30;

    private static final int NEAR_DAYS = 3;
    private static final String SOURCE_EMAIL = "email:";
    /** The kinds that a phone hears of whatever their date. */
    private static final Set<TodoKind> TOLD_KINDS = EnumSet.of(TodoKind.PAYMENT, TodoKind.FINE);

    /** A todo title is one short line. */
    static final int TITLE_LENGTH = 60;

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.UK);
    private static final Set<State> NEEDS_ACTION = EnumSet.of(State.DUE_SOON, State.OVERDUE);
    private static final Comparator<Todo> BY_DUE = Comparator
            .comparing(Todo::getDueOn, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(Todo::getCreatedOn);

    private final TodoRepository todoRepository;
    private final VehicleRepository vehicleRepository;
    private final InsurancePolicyRepository policyRepository;
    private final HouseItemRepository houseItemRepository;
    private final BillRepository billRepository;
    private final TripRepository tripRepository;
    private final Households households;
    private final AppUserRepository userRepository;
    private final PushNotifications notifications;

    public TodoService(TodoRepository todoRepository, VehicleRepository vehicleRepository,
                       InsurancePolicyRepository policyRepository, HouseItemRepository houseItemRepository,
                       BillRepository billRepository, TripRepository tripRepository, Households households,
                       AppUserRepository userRepository, PushNotifications notifications) {
        this.todoRepository = todoRepository;
        this.vehicleRepository = vehicleRepository;
        this.policyRepository = policyRepository;
        this.houseItemRepository = houseItemRepository;
        this.billRepository = billRepository;
        this.tripRepository = tripRepository;
        this.households = households;
        this.userRepository = userRepository;
        this.notifications = notifications;
    }

    /**
     * The open todos by due date, then the todos closed in the last 30 days. First the rules run, because time
     * makes a date near without any save.
     */
    @Transactional
    public List<TodoView> list(UUID householdId, LocalDate today) {
        FamilyGroup household = households.get(householdId);
        applyRules(household, today);
        LocalDate shownFrom = today.minusDays(CLOSED_SHOWN_DAYS);
        List<Todo> todos = todoRepository.findAllByHousehold(household);
        return Stream.concat(
                        todos.stream().filter(Todo::isOpen).sorted(BY_DUE),
                        todos.stream().filter(todo -> !todo.isOpen() && !todo.getClosedOn().isBefore(shownFrom))
                                .sorted(Comparator.comparing(Todo::getClosedOn).reversed()))
                .map(TodoService::view)
                .toList();
    }

    @Transactional
    public TodoView add(UUID householdId, TodoInput input, Actor member) {
        FamilyGroup household = households.get(householdId);
        Todo todo = new Todo(household, TodoOrigin.MEMBER, LocalDate.now());
        apply(household, todo, required("todo", input));
        todo.setLastChange(member.changeNow());
        return view(todoRepository.save(todo));
    }

    /** A member changes what a todo says. Its origin and its source stay. */
    @Transactional
    public TodoView change(UUID householdId, UUID id, TodoInput input, Actor member) {
        FamilyGroup household = households.get(householdId);
        Todo todo = find(household, id);
        apply(household, todo, required("todo", input));
        todo.setLastChange(member.changeNow());
        return view(todo);
    }

    /** A member says who does a todo. The new assignee hears of it, unless they chose it themselves. */
    @Transactional
    public TodoView assign(UUID householdId, UUID id, Long memberId, AppUser by) {
        FamilyGroup household = households.get(householdId);
        Todo todo = find(household, id);
        AppUser assignee = memberId == null ? null : userRepository.findAllByFamilyGroup(household).stream()
                .filter(member -> member.getId().equals(memberId)).findFirst()
                .orElseThrow(() -> new ItemNotFoundException("The household has no member " + memberId + "."));
        assign(todo, assignee, by.getId(), by.shortName());
        todo.setLastChange(Actor.member(by).changeNow());
        return view(todo);
    }

    private void assign(Todo todo, AppUser assignee, Long byId, String byName) {
        boolean changed = assignee != null
                && (todo.getAssignee() == null || !todo.getAssignee().getId().equals(assignee.getId()));
        todo.setAssignee(assignee);
        if (changed && todo.isOpen() && !assignee.getId().equals(byId)) {
            notifications.todoAssigned(assignee, byName, todo);
        }
    }

    /**
     * The agent changes a todo for the member who asked in a chat. A rule's todo repeats the date of its item, so
     * the date changes there.
     */
    @Transactional
    public TodoView changeFromAgent(UUID householdId, UUID id, AgentTodoChange change, AppUser askedBy) {
        FamilyGroup household = households.get(householdId);
        Todo todo = find(household, id);
        if (change.dueOn() != null && todo.getOrigin() == TodoOrigin.RULE) {
            throw new IllegalArgumentException("Hestia made this todo from a date. Change the date of the car, policy, "
                    + "house item or bill, and the todo follows.");
        }
        Optional.ofNullable(optional("title", change.title())).ifPresent(todo::setTitle);
        Optional.ofNullable(optionalLong("notes", change.notes())).ifPresent(todo::setNotes);
        Optional.ofNullable(change.dueOn()).ifPresent(todo::setDueOn);
        Optional.ofNullable(notNegative("amount", change.amount())).ifPresent(todo::setAmount);
        if (change.assignee() != null) {
            assign(todo, memberNamed(household, change.assignee()), askedBy.getId(), askedBy.shortName());
        }
        todo.setLastChange(Actor.AGENT.changeNow());
        return view(todo);
    }

    /**
     * The agent puts what it found or drafted on any open todo. The last change stays: it says who last changed what
     * the todo asks for.
     */
    @Transactional
    public TodoView prepare(UUID householdId, UUID id, String prepared) {
        Todo todo = find(households.get(householdId), id);
        if (!todo.isOpen()) {
            throw new IllegalArgumentException("The todo is closed, so there is nothing to prepare.");
        }
        SafeText.requireNoLink("The prepared text", Stream.of(requiredLong("prepared", prepared)));
        todo.setPrepared(prepared.strip());
        return view(todo);
    }

    /** Null for "anyone". */
    private AppUser memberNamed(FamilyGroup household, String name) {
        if (name.strip().equalsIgnoreCase("anyone")) {
            return null;
        }
        List<AppUser> members = userRepository.findAllByFamilyGroup(household);
        List<AppUser> named = members.stream()
                .filter(member -> name.strip().equalsIgnoreCase(member.shortName())
                        || name.strip().equalsIgnoreCase(Actor.member(member).name()))
                .toList();
        if (named.size() != 1) {
            throw new IllegalArgumentException("assignee must be 'anyone' or one of: "
                    + members.stream().map(member -> Actor.member(member).name()).collect(Collectors.joining(", ")) + ".");
        }
        return named.getFirst();
    }

    /**
     * The agent adds a todo. When the same email already made this todo (see {@link #sourceKeyOf}), or when an open
     * todo has the same title and the same link, nothing changes and that todo comes back.
     */
    @Transactional
    public TodoView addFromAgent(UUID householdId, AgentTodoInput input) {
        FamilyGroup household = households.get(householdId);
        AgentTodoInput given = required("todo", input);
        TodoInput what = new TodoInput(given.title(), given.notes(), given.kind(), given.dueOn(), given.amount(),
                given.vehicleId(), given.policyId(), given.houseItemId(), given.billId(), given.tripId());
        String sourceKey = given.sourceEmailId() == null ? null
                : sourceKeyOf(required("sourceEmailId", given.sourceEmailId().strip()), what);
        List<Todo> todos = todoRepository.findAllByHousehold(household);
        Optional<Todo> same = sourceKey != null
                ? todos.stream().filter(todo -> sourceKey.equals(todo.getSourceKey())).findFirst()
                : todos.stream().filter(Todo::isOpen).filter(todo -> sameTodo(todo, what)).findFirst();
        if (same.isPresent()) {
            return view(same.get());
        }
        Todo todo = new Todo(household, TodoOrigin.AGENT, LocalDate.now());
        apply(household, todo, what);
        todo.setSourceKey(sourceKey);
        todo.setBasis(optional("basis", given.basis()));
        todo.setLastChange(Actor.AGENT.changeNow());
        log.info("Agent added a {} todo in household {}", todo.getKind(), householdId);
        return view(todoRepository.save(todo));
    }

    /**
     * Keeps the todos that the agent made from the member's email since the time, so that their phone hears of them:
     * a payment, a fine, or a deadline in the next days. The rest only shows in the app.
     */
    @Transactional
    public void keepToTell(AppUser member, Instant since) {
        String fromTheirMail = SOURCE_EMAIL + member.getId() + ":";
        LocalDate firstDay = since.atZone(ZoneId.systemDefault()).toLocalDate();
        LocalDate today = LocalDate.now();
        todoRepository.findAllByHousehold(member.getFamilyGroup()).stream()
                .filter(todo -> todo.isOpen() && todo.getOrigin() == TodoOrigin.AGENT)
                .filter(todo -> todo.getSourceKey() != null && todo.getSourceKey().startsWith(fromTheirMail))
                // A chat can change an older todo, so the day it was made counts too.
                .filter(todo -> !todo.getCreatedOn().isBefore(firstDay)
                        && todo.getLastChange().getBy() == LastChange.Author.AGENT
                        && !todo.getLastChange().getAt().isBefore(since))
                .filter(todo -> TOLD_KINDS.contains(todo.getKind()) || isNear(todo, today))
                .forEach(todo -> todo.setMemberToTell(member));
    }

    /** The kept todos that the member must hear of now. The caller tells them, so the next call gives only others. */
    @Transactional
    public List<Todo> takeToTell(AppUser member) {
        LocalDate today = LocalDate.now();
        List<Todo> due = todoRepository.findAllByHouseholdAndMemberToTellAndClosedOnIsNull(member.getFamilyGroup(), member)
                .stream().filter(todo -> cannotWait(todo, today)).sorted(BY_DUE).toList();
        due.forEach(todo -> todo.setMemberToTell(null));
        return due;
    }

    /** A payment with a later date waits until that date is near. */
    private static boolean cannotWait(Todo todo, LocalDate today) {
        return todo.getKind() == TodoKind.FINE || todo.getDueOn() == null || isNear(todo, today);
    }

    private static boolean isNear(Todo todo, LocalDate today) {
        return todo.getDueOn() != null && !todo.getDueOn().isAfter(today.plusDays(NEAR_DAYS));
    }

    /** A member did it. A member can close any todo. */
    @Transactional
    public TodoView done(UUID householdId, UUID id, Actor member) {
        Todo todo = find(households.get(householdId), id);
        if (todo.isOpen()) {
            todo.close(Todo.Closed.DONE, member.name(), LocalDate.now());
            todo.setLastChange(member.changeNow());
        }
        return view(todo);
    }

    /**
     * The agent closes a todo: any todo when a member asks in a chat, else only one that it made. Why: an email
     * must not close what a member wrote, and a rule's todo closes when its date moves on.
     */
    @Transactional
    public TodoView closeFromAgent(UUID householdId, UUID id, Todo.Closed because, String basis, boolean memberAsks) {
        Todo todo = find(households.get(householdId), id);
        if (todo.getOrigin() != TodoOrigin.AGENT && !memberAsks) {
            throw new IllegalArgumentException("Only a member can close this todo. Tell the member what you found.");
        }
        if (todo.isOpen()) {
            todo.close(because, Actor.AGENT.name(), LocalDate.now());
            todo.setBasis(Optional.ofNullable(optional("basis", basis)).orElse(todo.getBasis()));
            todo.setLastChange(Actor.AGENT.changeNow());
        }
        return view(todo);
    }

    @Transactional
    public TodoView reopen(UUID householdId, UUID id, Actor member) {
        Todo todo = find(households.get(householdId), id);
        if (!todo.isOpen()) {
            todo.reopen();
            todo.setLastChange(member.changeNow());
        }
        return view(todo);
    }

    /**
     * A member's own todo goes. A todo from the agent or a rule closes as not needed instead, because its
     * source key must stay: else the same email or date makes it again.
     */
    @Transactional
    public void remove(UUID householdId, UUID id, Actor member) {
        Todo todo = find(households.get(householdId), id);
        if (todo.getSourceKey() == null) {
            todoRepository.delete(todo);
        } else if (todo.isOpen()) {
            todo.close(Todo.Closed.NOT_NEEDED, member.name(), LocalDate.now());
            todo.setLastChange(member.changeNow());
        }
    }

    /**
     * Adds a todo for each date that is near or past, and closes the rule todos whose need is gone. A todo's key
     * holds its date, so a new date makes a new todo. A todo that a member closed stays closed. Its title is
     * short, like "Book an MOT": the app shows the item that it links to.
     */
    void applyRules(FamilyGroup household, LocalDate today) {
        List<RuleTodo> needed = ruleTodos(household, today);
        Set<String> neededKeys = needed.stream().map(RuleTodo::key).collect(Collectors.toSet());
        Map<String, Todo> byKey = todoRepository.findAllByHousehold(household).stream()
                .filter(todo -> todo.getSourceKey() != null)
                .collect(Collectors.toMap(Todo::getSourceKey, Function.identity(), (first, second) -> first));
        byKey.values().stream()
                .filter(todo -> todo.getOrigin() == TodoOrigin.RULE && todo.isOpen())
                .filter(todo -> !neededKeys.contains(todo.getSourceKey()))
                .forEach(todo -> todo.close(Todo.Closed.NOT_NEEDED, Actor.AGENT.name(), today));
        needed.stream()
                .filter(rule -> !byKey.containsKey(rule.key()))
                .forEach(rule -> todoRepository.save(rule.toTodo(household, today)));
    }

    private List<RuleTodo> ruleTodos(FamilyGroup household, LocalDate today) {
        List<RuleTodo> needed = new ArrayList<>();
        for (Vehicle car : vehicleRepository.findAllByHouseholdOrderByName(household)) {
            if (car.getSoldOn() != null) {
                continue;
            }
            StatusView mot = Statuses.mot(car, today);
            if (NEEDS_ACTION.contains(mot.state())) {
                needed.add(new RuleTodo("MOT:%s:%s".formatted(car.getId(), mot.date()), TodoKind.MOT,
                        "Book an MOT", mot.date(), todo -> todo.setVehicle(car),
                        "The MOT runs out on " + DAY.format(mot.date())));
            }
            StatusView tax = Statuses.roadTax(car, today);
            if (NEEDS_ACTION.contains(tax.state()) && !Boolean.TRUE.equals(car.getRoadTaxDirectDebit())) {
                needed.add(new RuleTodo("ROAD_TAX:%s:%s".formatted(car.getId(), tax.date()), TodoKind.ROAD_TAX,
                        "Tax the car", tax.date(), todo -> todo.setVehicle(car),
                        "The road tax runs out on " + DAY.format(tax.date()) + ", and it is not on Direct Debit"));
            }
            StatusView service = Statuses.service(car, today);
            if (NEEDS_ACTION.contains(service.state())) {
                needed.add(new RuleTodo("SERVICE:%s:%s:%s".formatted(car.getId(), car.getServiceDue(), car.getServiceDueKm()),
                        TodoKind.SERVICE, "Book a service", service.date(), todo -> todo.setVehicle(car),
                        serviceBasis(car)));
            }
        }
        for (InsurancePolicy policy : policyRepository.findAllByHousehold(household)) {
            if (policy.getStatus() == PolicyStatus.ENDED
                    || (policy.getVehicle() != null && policy.getVehicle().getSoldOn() != null)) {
                continue;
            }
            StatusView renewal = Statuses.ofDate(policy.getRenewalDate(), today);
            if (renewal.state() == State.DUE_SOON) {
                needed.add(new RuleTodo("RENEWAL:%s:%s".formatted(policy.getId(), renewal.date()), TodoKind.RENEWAL,
                        "Compare renewal prices", renewal.date(), todo -> todo.setPolicy(policy),
                        "It renews on " + DAY.format(renewal.date())));
            } else if (renewal.state() == State.OVERDUE) {
                needed.add(new RuleTodo("RAN_OUT:%s:%s".formatted(policy.getId(), renewal.date()), TodoKind.RENEWAL,
                        "Check that it renewed", renewal.date(), todo -> todo.setPolicy(policy),
                        "It was due to renew on " + DAY.format(renewal.date()) + ", and no new date is known"));
            }
        }
        for (HouseItem item : houseItemRepository.findAllByHousehold(household)) {
            houseItemTodo(item, today).ifPresent(needed::add);
        }
        for (Bill bill : billRepository.findAllByHousehold(household)) {
            StatusView contractEnd = Statuses.ofBill(bill, false, today);
            if (NEEDS_ACTION.contains(contractEnd.state())) {
                needed.add(new RuleTodo("CONTRACT_END:%s:%s".formatted(bill.getId(), contractEnd.date()),
                        TodoKind.RENEWAL, renewalTitle(bill), contractEnd.date(), todo -> todo.setBill(bill),
                        "The contract ends on " + DAY.format(contractEnd.date())));
            }
        }
        return needed;
    }

    /** A check that is near or past, or a warranty that ends soon. A warranty that ended needs nothing. */
    private static Optional<RuleTodo> houseItemTodo(HouseItem item, LocalDate today) {
        StatusView due = Statuses.ofHouseItem(item, today);
        Consumer<Todo> link = todo -> todo.setHouseItem(item);
        if (item.getKind() == HouseItemKind.CHECK && NEEDS_ACTION.contains(due.state())) {
            return Optional.of(new RuleTodo("CHECK:%s:%s".formatted(item.getId(), due.date()), TodoKind.SERVICE,
                    titleAbout("Book the %s", item.getName()), due.date(), link,
                    "It is due on " + DAY.format(due.date())));
        }
        if (item.getKind() == HouseItemKind.APPLIANCE && due.state() == State.DUE_SOON) {
            return Optional.of(new RuleTodo("WARRANTY:%s:%s".formatted(item.getId(), due.date()), TodoKind.WARRANTY,
                    titleAbout("Check the %s before its warranty ends", item.getName()), due.date(), link,
                    "The warranty ends on " + DAY.format(due.date())));
        }
        return Optional.empty();
    }

    private static String renewalTitle(Bill bill) {
        return switch (bill.getKind()) {
            case MORTGAGE -> "Find a new mortgage deal";
            case RENT -> "Check the tenancy renewal";
            case ENERGY -> "Compare energy deals";
            case BROADBAND -> "Compare broadband deals";
            case MOBILE -> "Compare mobile deals";
            default -> titleAbout("Compare deals for %s", bill.getName());
        };
    }

    /**
     * A title about an item that a member named, at most TITLE_LENGTH characters: a long name is cut short.
     * The name starts in lower case, as in "Book the boiler service", unless it starts with an acronym.
     */
    static String titleAbout(String template, String name) {
        String inLine = name.length() > 1 && Character.isUpperCase(name.charAt(1))
                ? name : name.substring(0, 1).toLowerCase(Locale.UK) + name.substring(1);
        String title = template.formatted(inLine);
        if (title.length() <= TITLE_LENGTH) {
            return title;
        }
        int room = TITLE_LENGTH - (title.length() - inLine.length()) - 1;
        return template.formatted(inLine.substring(0, Math.max(room, 1)).strip() + "…");
    }

    private static String serviceBasis(Vehicle car) {
        List<String> due = new ArrayList<>();
        if (car.getServiceDue() != null) {
            due.add("on " + DAY.format(car.getServiceDue()));
        }
        if (car.getServiceDueKm() != null) {
            due.add("at %,d km".formatted(car.getServiceDueKm()));
        }
        return "The service is due " + String.join(" or ", due);
    }

    /**
     * A todo that a rule makes. need names the rule, the item and the date, like "MOT:<car id>:2027-06-27".
     * link sets the item that the todo is about.
     */
    private record RuleTodo(String need, TodoKind kind, String title, LocalDate dueOn, Consumer<Todo> link,
                            String basis) {

        String key() {
            return "rule:" + need;
        }

        Todo toTodo(FamilyGroup household, LocalDate today) {
            Todo todo = new Todo(household, TodoOrigin.RULE, today);
            todo.setTitle(title);
            todo.setKind(kind);
            todo.setDueOn(dueOn);
            link.accept(todo);
            todo.setSourceKey(key());
            todo.setBasis(basis);
            todo.setLastChange(Actor.AGENT.changeNow());
            return todo;
        }
    }

    private void apply(FamilyGroup household, Todo todo, TodoInput input) {
        todo.setTitle(required("title", input.title()));
        todo.setNotes(optionalLong("notes", input.notes()));
        todo.setKind(kindOf(input));
        todo.setDueOn(input.dueOn());
        todo.setAmount(notNegative("amount", input.amount()));
        long links = Stream.of(input.vehicleId(), input.policyId(), input.houseItemId(), input.billId(), input.tripId())
                .filter(Objects::nonNull).count();
        if (links > 1) {
            throw new IllegalArgumentException("A todo can name one of vehicleId, policyId, houseItemId, billId and tripId.");
        }
        todo.setVehicle(input.vehicleId() == null ? null : vehicleRepository.findByIdAndHousehold(input.vehicleId(), household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no vehicle " + input.vehicleId() + ".")));
        todo.setPolicy(input.policyId() == null ? null : policyRepository.findByIdAndHousehold(input.policyId(), household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no insurance policy " + input.policyId() + ".")));
        todo.setHouseItem(input.houseItemId() == null ? null : houseItemRepository.findByIdAndHousehold(input.houseItemId(), household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no house item " + input.houseItemId() + ".")));
        todo.setBill(input.billId() == null ? null : billRepository.findByIdAndHousehold(input.billId(), household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no bill " + input.billId() + ".")));
        todo.setTrip(input.tripId() == null ? null : tripRepository.findByIdAndHousehold(input.tripId(), household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no trip " + input.tripId() + ".")));
    }

    /**
     * One email makes one todo of each kind. OTHER says nothing about the need, so there the day tells the needs
     * apart: a school letter can hold several. The title cannot, because the agent words it differently each time.
     */
    private static String sourceKeyOf(String emailId, TodoInput what) {
        String key = SOURCE_EMAIL + "%s:%s".formatted(emailId, kindOf(what));
        return kindOf(what) == TodoKind.OTHER && what.dueOn() != null ? key + ":" + what.dueOn() : key;
    }

    private static TodoKind kindOf(TodoInput input) {
        return input.kind() == null ? TodoKind.OTHER : input.kind();
    }

    private static boolean sameTodo(Todo todo, TodoInput input) {
        return todo.getTitle().strip().equalsIgnoreCase(input.title() == null ? "" : input.title().strip())
                && Objects.equals(todo.getVehicle() == null ? null : todo.getVehicle().getId(), input.vehicleId())
                && Objects.equals(todo.getPolicy() == null ? null : todo.getPolicy().getId(), input.policyId())
                && Objects.equals(todo.getHouseItem() == null ? null : todo.getHouseItem().getId(), input.houseItemId())
                && Objects.equals(todo.getBill() == null ? null : todo.getBill().getId(), input.billId())
                && Objects.equals(todo.getTrip() == null ? null : todo.getTrip().getId(), input.tripId());
    }

    private Todo find(FamilyGroup household, UUID id) {
        return todoRepository.findByIdAndHousehold(id, household)
                .orElseThrow(() -> new ItemNotFoundException("The household has no todo " + id + "."));
    }

    private static TodoView view(Todo todo) {
        return new TodoView(todo.getId(), todo.getTitle(), todo.getNotes(), todo.getPrepared(), todo.getKind(), todo.getDueOn(),
                todo.getAmount(), todo.getVehicle() == null ? null : todo.getVehicle().getId(),
                todo.getPolicy() == null ? null : todo.getPolicy().getId(),
                todo.getHouseItem() == null ? null : todo.getHouseItem().getId(),
                todo.getBill() == null ? null : todo.getBill().getId(),
                todo.getTrip() == null ? null : todo.getTrip().getId(), todo.getOrigin(), todo.getBasis(),
                todo.getCreatedOn(), todo.getClosedOn(), todo.getClosedBecause(), todo.getClosedBy(),
                todo.getLastChange() == null ? null : Source.of(todo.getLastChange()), Assignee.of(todo.getAssignee()));
    }
}
