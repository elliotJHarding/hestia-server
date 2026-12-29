package com.harding.hestia.service.area;

import com.harding.hestia.dto.area.WebJobDtos.WebJobPlanInput;
import com.harding.hestia.dto.area.WebJobDtos.WebJobPlanView;
import com.harding.hestia.dto.area.WebJobDtos.WebJobPlanView.State;
import com.harding.hestia.entity.agent.UnattendedRun;
import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.area.WebJobPlan;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.TodoRepository;
import com.harding.hestia.repository.WebJobPlanRepository;
import com.harding.hestia.service.agent.HouseholdAgents;
import com.harding.hestia.service.agent.UnattendedRuns;
import com.harding.hestia.service.mcp.AgentGuides;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static com.harding.hestia.service.area.Fields.requiredLong;

/**
 * Asks the household's agent to write a web job: it knows the household, and the browser agent does not. The member
 * waits for it, so a plan that takes too long or fails gives way to the plain form.
 */
@Service
public class WebJobPlanService {

    /** A member who opens the form again soon gets the same plan. */
    private static final Duration GOOD_FOR = Duration.ofMinutes(10);
    private static final Duration LONGEST_WAIT = Duration.ofMinutes(3);
    private static final int MOST_QUESTIONS = 4;
    private static final int LONGEST_QUESTION = 200;

    private static final String TASK = """
            [Hestia task. Member: %s. They wait for this on the "Do it for me" form, and cannot answer in this session.]

            Write the web job for one todo. Follow the web-job guide, and save it with hestia__save_web_job_plan.
            planId: %s
            todoId: %s
            title: %s""";

    private final WebJobPlanRepository plans;
    private final TodoRepository todos;
    private final Households households;
    private final HouseholdAgents agents;
    private final UnattendedRuns runs;
    private final AgentGuides guides;
    private final PreferenceService preferences;
    private final TransactionTemplate transaction;

    public WebJobPlanService(WebJobPlanRepository plans, TodoRepository todos, Households households, HouseholdAgents agents,
                             UnattendedRuns runs, AgentGuides guides, PreferenceService preferences, TransactionTemplate transaction) {
        this.plans = plans;
        this.todos = todos;
        this.households = households;
        this.agents = agents;
        this.runs = runs;
        this.guides = guides;
        this.preferences = preferences;
        this.transaction = transaction;
    }

    /** Starts the plan, or gives the one that the member has already. */
    public WebJobPlanView start(AppUser member, UUID todoId) {
        agents.requireAgentFor(member);
        WebJobPlan plan = transaction.execute(status -> {
            Todo todo = openTodo(member, todoId);
            Instant now = Instant.now();
            return newest(todo, member).filter(last -> isUsable(last, now))
                    .orElseGet(() -> plans.save(new WebJobPlan(todo, member, now)));
        });
        if (stateOf(plan, Instant.now()) == State.PREPARING) {
            runs.runLater(plan.getId(), plans, this::taskFor);
        }
        return view(plan);
    }

    @Transactional(readOnly = true)
    public WebJobPlanView get(AppUser member, UUID todoId) {
        return newest(openTodo(member, todoId), member).map(WebJobPlanService::view)
                .orElseThrow(() -> new ItemNotFoundException("Nobody asked for a plan of todo " + todoId + "."));
    }

    /** From the agent. */
    @Transactional
    public Map<String, Boolean> write(UUID householdId, WebJobPlanInput input) {
        WebJobPlan plan = Optional.ofNullable(input.planId()).flatMap(plans::findById)
                .filter(found -> found.householdId().equals(householdId) && found.getStatus() == UnattendedRun.Status.RUNNING)
                .orElseThrow(() -> new IllegalArgumentException("Only the task that Hestia started can write this plan. Use its planId."));
        List<String> questions = Optional.ofNullable(input.questions()).orElse(List.of()).stream()
                .map(question -> question.strip().replaceAll("\\s+", " ")).filter(question -> !question.isEmpty()).toList();
        if (questions.size() > MOST_QUESTIONS || questions.stream().anyMatch(question -> question.length() > LONGEST_QUESTION)) {
            throw new IllegalArgumentException("Give at most %d questions, each at most %d characters.".formatted(MOST_QUESTIONS, LONGEST_QUESTION));
        }
        plan.write(requiredLong("brief", input.brief()), questions);
        return Map.of("saved", true);
    }

    private String taskFor(WebJobPlan plan) {
        return preferences.forTaskOf(plan.getMember()) + guides.forTask(TASK.formatted(plan.getMember().shortName(), plan.getId(),
                plan.getTodo().getId(), plan.getTodo().getTitle()), "web-job");
    }

    private Todo openTodo(AppUser member, UUID todoId) {
        return todos.findByIdAndHousehold(todoId, households.get(member.getFamilyGroup().getUuid())).filter(Todo::isOpen)
                .orElseThrow(() -> new ItemNotFoundException("The household has no open todo " + todoId + "."));
    }

    private Optional<WebJobPlan> newest(Todo todo, AppUser member) {
        return plans.findFirstByTodoAndMemberOrderByStartedAtDesc(todo, member);
    }

    private static boolean isUsable(WebJobPlan plan, Instant now) {
        return stateOf(plan, now) != State.FAILED && plan.getStartedAt().plus(GOOD_FOR).isAfter(now);
    }

    private static State stateOf(WebJobPlan plan, Instant now) {
        if (plan.getBrief() != null) {
            return State.READY;
        }
        boolean isWorking = plan.getStatus() == UnattendedRun.Status.RUNNING && plan.getStartedAt().plus(LONGEST_WAIT).isAfter(now);
        return isWorking ? State.PREPARING : State.FAILED;
    }

    private static WebJobPlanView view(WebJobPlan plan) {
        return new WebJobPlanView(stateOf(plan, Instant.now()), plan.getBrief(), plan.getQuestions());
    }
}
