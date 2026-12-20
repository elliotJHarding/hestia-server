package com.harding.meals.service.discovery;

import com.harding.meals.entity.chat.ChatConversation;
import com.harding.meals.entity.chat.ChatTask;
import com.harding.meals.entity.user.AppUser;
import com.harding.meals.properties.AgentProperties;
import com.harding.meals.service.chat.ChatService;
import com.harding.meals.service.mail.MailConnectionService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Discovery fills the Cars and Insurance areas from one member's inbox, so that a new household does not see
 * empty dashboards. It is a chat that the server starts for the member: the agent does the work with its Hestia
 * tools, then replies with one summary. See DESIGN.md "Discovery".
 */
@Service
public class DiscoveryService {

    static final String SHOWN_TEXT = "Look through my inbox and fill in Cars and Insurance.";

    /**
     * The steps are in the discovery guide (resources/agent-guides). Its search and read budgets stay well under
     * the household's hourly mail limits (60 searches, 200 reads), so that a member's own chat still works.
     */
    private static final String BRIEF = """
            Discovery task: fill the Cars and Insurance areas from %1$s's inbox. Give search_mail member "%1$s". \
            Read hestia__guide topic discovery first, and follow it.""";

    private final ChatService chatService;
    private final MailConnectionService mailConnections;
    private final AgentProperties properties;

    public DiscoveryService(ChatService chatService, MailConnectionService mailConnections, AgentProperties properties) {
        this.chatService = chatService;
        this.mailConnections = mailConnections;
        this.properties = properties;
    }

    /**
     * What the Home screen needs for its discovery suggestion. lastConversationId is null until the member
     * starts a discovery.
     */
    public record DiscoveryStatus(boolean inboxConnected, UUID lastConversationId, Instant lastRunAt) {
    }

    public DiscoveryStatus statusOf(AppUser member) {
        Optional<ChatConversation> last = chatService.lastTaskOf(member, ChatTask.DISCOVERY);
        return new DiscoveryStatus(mailConnections.connectionOf(member).isPresent(),
                last.map(ChatConversation::getId).orElse(null),
                last.map(ChatConversation::getUpdatedAt).orElse(null));
    }

    /** Starts a discovery of the member's own inbox. The chat that it returns gets the summary. */
    public ChatConversation start(AppUser member) {
        if (member.getFamilyGroup() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Join a household before Hestia fills its areas.");
        }
        if (mailConnections.connectionOf(member).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Connect your inbox before Hestia looks through it.");
        }
        String brief = BRIEF.formatted(member.getPublicDetails().getName());
        return chatService.startTask(member, ChatTask.DISCOVERY, SHOWN_TEXT, brief,
                Duration.ofSeconds(properties.getMaxDiscoveryWaitSeconds()));
    }
}
