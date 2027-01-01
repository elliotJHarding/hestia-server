package com.harding.hestia.service.area;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.dto.area.WebJobDtos.*;
import com.harding.hestia.dto.area.WebJobDtos.ChatJobStart.Outcome;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.area.WebJob;
import com.harding.hestia.entity.area.WebJob.Status;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.AgentTokenRepository;
import com.harding.hestia.repository.ChatConversationRepository;
import com.harding.hestia.repository.TodoRepository;
import com.harding.hestia.repository.WebJobRepository;
import com.harding.hestia.service.chat.WebAnswers;
import com.harding.hestia.service.push.PushNotifications;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static com.harding.hestia.service.area.Fields.optionalLong;
import static com.harding.hestia.service.area.Fields.requiredLong;

/**
 * Gives work to the household's runner, for a todo or for a chat. The runner fetches its jobs, so nothing on the household's own network is
 * public. It does one job at a time.
 */
@Service
public class WebJobService {

    private static final Duration SHOWN = Duration.ofDays(30);
    private static final int LONGEST_TURN = 4_000;
    private static final int MOST_STEPS = 100;
    private static final int LONGEST_STEP = 160;
    private static final String NOTHING_FOUND = "I couldn’t find this out. Try again, or ask me in another way.";
    private static final String LOST = "Hestia lost its browser before it finished. Try again.";

    private final WebJobRepository jobs;
    private final TodoRepository todos;
    private final AgentTokenRepository tokens;
    private final Households households;
    private final PushNotifications notifications;
    private final ChatConversationRepository chats;
    private final WebAnswers webAnswers;

    public WebJobService(WebJobRepository jobs, TodoRepository todos, AgentTokenRepository tokens, Households households,
                         PushNotifications notifications, ChatConversationRepository chats, WebAnswers webAnswers) {
        this.jobs = jobs;
        this.todos = todos;
        this.tokens = tokens;
        this.households = households;
        this.notifications = notifications;
        this.chats = chats;
        this.webAnswers = webAnswers;
    }

    /** The newest job of each todo, and of each of the member's own chats. */
    @Transactional
    public WebJobs list(AppUser member) {
        FamilyGroup household = households.get(member.getFamilyGroup().getUuid());
        Instant now = Instant.now();
        Set<UUID> seen = new HashSet<>();
        List<WebJobView> newest = jobs.findAllByHouseholdAndAskedAtAfterOrderByAskedAtDesc(household, now.minus(SHOWN)).stream()
                .filter(job -> mayKnow(job, member))
                .filter(job -> seen.add(job.getChat() == null ? job.getTodo().getId() : job.getChat().getId()))
                .peek(job -> endIfLost(job, now))
                .map(job -> view(job, member))
                .toList();
        return new WebJobs(hasRunner(household), newest);
    }

    /** The member approves the brief: it is all that the runner gets. */
    @Transactional
    public WebJobView ask(AppUser member, UUID todoId, String brief) {
        FamilyGroup household = households.get(member.getFamilyGroup().getUuid());
        Todo todo = todos.findByIdAndHousehold(todoId, household).filter(Todo::isOpen)
                .orElseThrow(() -> new ItemNotFoundException("The household has no open todo " + todoId + "."));
        requireRunner(household);
        Instant now = Instant.now();
        boolean busy = jobs.findAllByTodo(todo).stream()
                .peek(job -> endIfLost(job, now))
                .anyMatch(job -> job.getStatus().isActive());
        if (busy) {
            throw new IllegalArgumentException("Hestia already works on this todo.");
        }
        return view(jobs.save(WebJob.forTodo(todo, member, requiredLong("brief", brief), now)), member);
    }

    /**
     * The agent starts a job from a chat. It starts at once only when it looks things up and the agent read no mail in
     * the chat: a false email could make the agent send private facts to a website. Otherwise the member approves it.
     * <p>
     * Only the agent's session of a chat knows the id of that chat, and a member must wait there for a reply. So a mail
     * triage, a daily review or a plan cannot start a job, also not while a member waits in some chat.
     */
    @Transactional
    public ChatJobStart startFromChat(UUID householdId, ChatJobInput input) {
        FamilyGroup household = households.get(householdId);
        ChatConversation chat = Optional.ofNullable(input.chatId()).flatMap(chats::findById)
                .filter(found -> isIn(household, found.getOwner()))
                .filter(found -> found.isAwaitingReply() && !found.isDoingServersTask())
                .orElseThrow(() -> new IllegalArgumentException("Only a chat in which a member waits for you can start this. "
                        + "Give the chatId that ends the member's message."));
        requireRunner(household);
        Instant now = Instant.now();
        List<WebJob> active = jobs.findAllByHouseholdOrderByAskedAt(household).stream()
                .peek(job -> endIfLost(job, now))
                .filter(job -> job.getStatus().isActive()).toList();
        if (active.stream().anyMatch(job -> job.getChat() != null && job.getChat().getId().equals(chat.getId()))) {
            throw new IllegalArgumentException("Hestia's browser already works for this chat. Its answer comes first.");
        }
        jobs.findAllByChatAndStatus(chat, Status.OFFERED).forEach(older -> older.end(Status.STOPPED, null, now));

        boolean lookUp = Boolean.TRUE.equals(input.onlyLooksUp());
        WebJob job = jobs.save(WebJob.offeredIn(chat, requiredLong("brief", input.brief()), lookUp, now));
        if (!lookUp || chat.isMailRead()) {
            return new ChatJobStart(Outcome.NEEDS_APPROVAL);
        }
        job.approve(now);
        return new ChatJobStart(active.isEmpty() ? Outcome.STARTED : Outcome.QUEUED);
    }

    @Transactional
    public WebJobView approve(AppUser member, UUID id) {
        WebJob job = find(member, id);
        if (job.getStatus() != Status.OFFERED) {
            throw new IllegalArgumentException("This job does not wait for your approval.");
        }
        job.approve(Instant.now());
        return view(job, member);
    }

    /** Any member can stop a job of a todo. This also turns down a job that Hestia offered. */
    @Transactional
    public WebJobView stop(AppUser member, UUID id) {
        WebJob job = find(member, id);
        if (job.getStatus().isActive() || job.getStatus() == Status.OFFERED) {
            job.end(Status.STOPPED, null, Instant.now());
        }
        return view(job, member);
    }

    /** True when this member can open the page now: to take it over, or to watch. The runner says which. */
    @Transactional(readOnly = true)
    public boolean canOpenPage(AppUser member, UUID id) {
        WebJob job = find(member, id);
        return isAsker(job, member) && isOnPage(job);
    }

    /** True while the runner has a page that its member can open. */
    @Transactional(readOnly = true)
    public boolean isOnPage(UUID householdId, UUID id) {
        return isOnPage(find(householdId, id));
    }

    private static boolean isOnPage(WebJob job) {
        return job.getStatus() == Status.NEEDS_MEMBER || job.getStatus() == Status.WORKING && job.getWatch() != null;
    }

    /** The runner does one job at a time, so a job that still runs when it asks for the next one was lost. */
    @Transactional
    public Optional<RunnerJob> takeNext(UUID householdId) {
        Instant now = Instant.now();
        List<WebJob> active = jobs.findAllByHouseholdOrderByAskedAt(households.get(householdId)).stream()
                .peek(job -> endIfLost(job, now))
                .filter(job -> job.getStatus().isActive()).toList();
        active.stream().filter(job -> job.getStatus() != Status.WAITING).forEach(job -> end(job, Status.FAILED, LOST, now));
        Optional<WebJob> next = active.stream().filter(job -> job.getStatus() == Status.WAITING).findFirst();
        next.ifPresent(job -> job.start(now));
        return next.map(job -> new RunnerJob(job.getId(), job.getBrief(), job.isLookUp()));
    }

    @Transactional(readOnly = true)
    public RunnerJobStatus statusOf(UUID householdId, UUID id) {
        return new RunnerJobStatus(find(householdId, id).getStatus());
    }

    /** The runner asks for the member. The turn is signed for the member's phone, so Hestia only checks its size. */
    @Transactional
    public RunnerJobStatus needMember(UUID householdId, UUID id, JsonNode turn) {
        WebJob job = find(householdId, id);
        String signed = signed(turn);
        if (job.isLookUp()) {
            throw new IllegalArgumentException("A look-up cannot ask the member for anything.");
        }
        if (job.getStatus() == Status.WORKING) {
            job.needMember(signed);
            notifications.webJobNeedsMember(job);
        }
        return new RunnerJobStatus(job.getStatus());
    }

    /** Signed like a turn. */
    @Transactional
    public RunnerJobStatus letMemberWatch(UUID householdId, UUID id, JsonNode watch) {
        WebJob job = find(householdId, id);
        String signed = signed(watch);
        if (job.getStatus().isActive()) {
            job.letMemberWatch(signed);
        }
        return new RunnerJobStatus(job.getStatus());
    }

    /** The words can come from a website, so they stay one short line. */
    @Transactional
    public void addStep(UUID householdId, UUID id, String text) {
        WebJob job = find(householdId, id);
        String line = text == null ? "" : text.strip().replaceAll("\\s+", " ");
        if (!line.isEmpty() && job.getStatus().isActive() && job.getSteps().size() < MOST_STEPS) {
            job.addStep(line.length() <= LONGEST_STEP ? line : line.substring(0, LONGEST_STEP - 1) + "…", Instant.now());
        }
    }

    private static String signed(JsonNode request) {
        if (request == null || !request.isObject() || request.toString().length() > LONGEST_TURN) {
            throw new IllegalArgumentException("turn must be a signed request.");
        }
        return request.toString();
    }

    @Transactional
    public RunnerJobStatus goOn(UUID householdId, UUID id) {
        WebJob job = find(householdId, id);
        if (job.getStatus() == Status.NEEDS_MEMBER) {
            job.goOn();
        }
        return new RunnerJobStatus(job.getStatus());
    }

    @Transactional
    public void finish(UUID householdId, UUID id, RunnerResult result) {
        WebJob job = find(householdId, id);
        // A member can stop the job while the runner writes its result.
        if (job.getStatus().isActive()) {
            end(job, result.done() ? Status.DONE : Status.FAILED, optionalLong("text", result.text()), Instant.now());
            if (job.getTodo() != null) {
                notifications.webJobEnded(job.getAskedBy(), job.getTodo(), result.done());
            }
        }
    }

    /** The result of a chat's job is an answer in the chat, so that the member can ask more about it. */
    private void end(WebJob job, Status how, String what, Instant now) {
        job.end(how, what, now);
        if (job.getChat() != null) {
            webAnswers.add(job.getChat(), what == null ? NOTHING_FOUND : what, job.getSteps().stream().map(line -> step(line).text()).toList());
        }
    }

    private void requireRunner(FamilyGroup household) {
        if (!hasRunner(household)) {
            throw new IllegalArgumentException("Hestia has no browser yet. Connect one first.");
        }
    }

    public boolean hasRunner(UUID householdId) {
        return hasRunner(households.get(householdId));
    }

    private boolean hasRunner(FamilyGroup household) {
        return tokens.findAllByHouseholdOrderByCreatedAt(household).stream()
                .anyMatch(token -> token.getTokenClass() == AgentTokenClass.RUNNER);
    }

    private void endIfLost(WebJob job, Instant now) {
        if (job.isLost(now)) {
            end(job, Status.FAILED, LOST, now);
        }
    }

    private WebJob find(UUID householdId, UUID id) {
        return jobs.findByIdAndHousehold(id, households.get(householdId))
                .orElseThrow(() -> new ItemNotFoundException("The household has no web job " + id + "."));
    }

    private WebJob find(AppUser member, UUID id) {
        return Optional.of(find(member.getFamilyGroup().getUuid(), id)).filter(job -> mayKnow(job, member))
                .orElseThrow(() -> new ItemNotFoundException("The household has no web job " + id + "."));
    }

    /** The household shares its todos. A chat is for one member only. */
    private static boolean mayKnow(WebJob job, AppUser member) {
        return job.getChat() == null || isAsker(job, member);
    }

    private static boolean isIn(FamilyGroup household, AppUser member) {
        return member.getFamilyGroup() != null && member.getFamilyGroup().getUuid().equals(household.getUuid());
    }

    private static boolean isAsker(WebJob job, AppUser member) {
        return job.getAskedBy().getId().equals(member.getId());
    }

    private static WebJobView view(WebJob job, AppUser member) {
        return new WebJobView(job.getId(), job.getTodo() == null ? null : job.getTodo().getId(),
                job.getChat() == null ? null : job.getChat().getId(), job.isLookUp(), job.getBrief(), job.getStatus(),
                job.getAskedBy().shortName(), job.getAskedAt(), job.getEndedAt(), job.getResult(),
                isAsker(job, member) ? job.getTurn() : null, isAsker(job, member) ? job.getWatch() : null,
                job.getSteps().stream().map(WebJobService::step).toList());
    }

    private static Step step(String line) {
        int space = line.indexOf(' ');
        return new Step(Instant.ofEpochMilli(Long.parseLong(line.substring(0, space))), line.substring(space + 1));
    }
}
