package com.harding.hestia.service.discovery;

import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatTask;
import com.harding.hestia.entity.discovery.DiscoveryStep;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.properties.AgentProperties;
import com.harding.hestia.repository.DiscoveryStepRepository;
import com.harding.hestia.service.agent.HouseholdAgents;
import com.harding.hestia.service.chat.ChatService;
import com.harding.hestia.service.mail.HouseholdMailService;
import com.harding.hestia.service.mail.MailConnectionService;
import com.harding.hestia.service.mcp.AgentGuides;
import com.harding.hestia.service.mcp.AgentGuides.DiscoveryArea;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

/**
 * Discovery fills the household's areas from one member's inbox, so that a new household does not see empty
 * screens. A run has one step for each area whose guide has a "## Discovery" section. The server starts the steps
 * one at a time, each as a task chat in its area, so that each agent session works on one area with its own mail
 * budget. A step starts only when the step before it has finished and the household's hourly mail limits still
 * leave room for the members' own chats. See DESIGN.md "Discovery".
 */
@Service
public class DiscoveryService {

    /** The most that the agent may use in one step. The brief tells the agent. */
    static final int STEP_SEARCHES = 12;
    static final int STEP_READS = 40;

    /** Mail that a step leaves free in the hour, for the members' own chats. */
    static final int MEMBER_SEARCHES = 10;
    static final int MEMBER_READS = 30;

    private static final String SHOWN_TEXT = "Look through my inbox and fill in %s.";

    private static final String BRIEF = """
            Discovery task for the %1$s area (guide topic "%2$s"): fill it from %3$s's inbox. Give search_mail \
            member "%3$s". Use at most %4$d searches and %5$d reads. Follow the discovery guide.""";

    private static final Logger log = LoggerFactory.getLogger(DiscoveryService.class);

    private final ChatService chatService;
    private final MailConnectionService mailConnections;
    private final HouseholdMailService householdMail;
    private final DiscoveryStepRepository steps;
    private final AgentGuides guides;
    private final HouseholdAgents agents;
    private final AgentProperties properties;

    public DiscoveryService(ChatService chatService, MailConnectionService mailConnections,
                            HouseholdMailService householdMail, DiscoveryStepRepository steps, AgentGuides guides,
                            HouseholdAgents agents, AgentProperties properties) {
        this.chatService = chatService;
        this.mailConnections = mailConnections;
        this.householdMail = householdMail;
        this.steps = steps;
        this.guides = guides;
        this.agents = agents;
        this.properties = properties;
    }

    /** One area of the member's last run. conversationId is null until the step starts. */
    public record StepStatus(String area, String name, DiscoveryStep.Status status, UUID conversationId) {
    }

    /** What the Home screen needs. steps is empty until the member starts a discovery. */
    public record DiscoveryStatus(boolean inboxConnected, List<StepStatus> steps, Instant lastRunAt) {
    }

    @Transactional(readOnly = true)
    public DiscoveryStatus statusOf(AppUser member) {
        List<DiscoveryStep> lastRun = lastRunOf(member);
        List<StepStatus> stepStatuses = lastRun.stream()
                .map(step -> new StepStatus(step.getArea(), nameOf(step.getArea()), step.status(),
                        step.getConversation() == null ? null : step.getConversation().getId()))
                .toList();
        Instant lastRunAt = lastRun.isEmpty() ? null : lastRun.getFirst().getQueuedAt();
        return new DiscoveryStatus(mailConnections.connectionOf(member).isPresent(), stepStatuses, lastRunAt);
    }

    /** Queues a discovery of the member's own inbox, one step for each area, and starts the first step if it can. */
    @Transactional
    public DiscoveryStatus start(AppUser member) {
        if (member.getFamilyGroup() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Join a household before Hestia fills its areas.");
        }
        agents.requireAgentFor(member);
        if (mailConnections.connectionOf(member).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Connect your inbox before Hestia looks through it.");
        }
        if (lastRunOf(member).stream().anyMatch(step -> !step.isFinished())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hestia is still looking through your inbox.");
        }
        UUID runId = UUID.randomUUID();
        List<DiscoveryArea> areas = guides.discoveryAreas();
        for (int position = 0; position < areas.size(); position++) {
            steps.save(new DiscoveryStep(member, runId, areas.get(position).key(), position));
        }
        advance(member);
        return statusOf(member);
    }

    /** Starts the next step of each run that waits, when the step before it has finished and the mail has room. */
    @Scheduled(fixedDelayString = "${hestia.discovery.advance-interval-ms:30000}")
    @Transactional
    public void advanceAll() {
        steps.findMembersWithWaitingSteps().stream().filter(agents::serves).forEach(this::advance);
    }

    private void advance(AppUser member) {
        List<DiscoveryStep> run = lastRunOf(member);
        if (run.stream().anyMatch(step -> step.status() == DiscoveryStep.Status.WORKING)) {
            return;
        }
        run.stream().filter(step -> step.status() == DiscoveryStep.Status.WAITING).findFirst().ifPresent(next -> {
            if (householdMail.hasRoomThisHour(member.getFamilyGroup(),
                    STEP_SEARCHES + MEMBER_SEARCHES, STEP_READS + MEMBER_READS)) {
                next.started(startStep(member, next.getArea()));
            } else {
                log.info("Discovery of {} for member {} waits for room in the household's mail limits",
                        next.getArea(), member.getId());
            }
        });
    }

    private ChatConversation startStep(AppUser member, String area) {
        String memberName = member.getPublicDetails().getName();
        return chatService.startTask(member, ChatTask.DISCOVERY, area, SHOWN_TEXT.formatted(nameOf(area)),
                guides.forTask(BRIEF.formatted(nameOf(area), area, memberName, STEP_SEARCHES, STEP_READS), "discovery", area),
                Duration.ofSeconds(properties.getMaxDiscoveryWaitSeconds()));
    }

    /** The area's display name. An area whose guide lost its discovery section keeps its key. */
    private String nameOf(String area) {
        return guides.discoveryAreas().stream()
                .filter(discoveryArea -> discoveryArea.key().equals(area))
                .map(DiscoveryArea::name)
                .findFirst()
                .orElse(area);
    }

    private List<DiscoveryStep> lastRunOf(AppUser member) {
        return steps.findFirstByMemberOrderByQueuedAtDesc(member)
                .map(last -> steps.findAllByMemberAndRunIdOrderByPosition(member, last.getRunId()))
                .orElse(List.of());
    }
}
