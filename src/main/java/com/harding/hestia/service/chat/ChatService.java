package com.harding.hestia.service.chat;

import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatMessage;
import com.harding.hestia.entity.chat.ChatTask;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.properties.AgentProperties;
import com.harding.hestia.repository.ChatConversationRepository;
import com.harding.hestia.repository.ChatMessageRepository;
import com.harding.hestia.repository.CustomAreaRepository;
import com.harding.hestia.repository.TodoRepository;
import com.harding.hestia.service.chat.AgentReplyWorker.AgentRequest;
import com.harding.hestia.service.agent.HouseholdAgents;
import com.harding.hestia.service.area.PreferenceService;
import com.harding.hestia.service.area.WebJobService;
import com.harding.hestia.service.mcp.AgentGuides;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
public class ChatService {

    private final ChatConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;
    private final AgentReplyWorker agentReplyWorker;
    private final CustomAreaRepository customAreaRepository;
    private final TodoRepository todoRepository;
    private final AgentGuides guides;
    private final HouseholdAgents agents;
    private final AgentProperties properties;
    private final PreferenceService preferences;
    private final ChatPictures pictures;
    private final WebJobService webJobs;
    private final WebAnswers webAnswers;

    public ChatService(ChatConversationRepository conversationRepository,
                       ChatMessageRepository messageRepository,
                       AgentReplyWorker agentReplyWorker,
                       CustomAreaRepository customAreaRepository,
                       TodoRepository todoRepository,
                       AgentGuides guides,
                       HouseholdAgents agents,
                       AgentProperties properties,
                       PreferenceService preferences,
                       ChatPictures pictures,
                       WebJobService webJobs,
                       WebAnswers webAnswers) {
        this.guides = guides;
        this.agents = agents;
        this.properties = properties;
        this.preferences = preferences;
        this.pictures = pictures;
        this.webJobs = webJobs;
        this.webAnswers = webAnswers;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.agentReplyWorker = agentReplyWorker;
        this.customAreaRepository = customAreaRepository;
        this.todoRepository = todoRepository;
    }

    public ChatConversation startConversation(AppUser owner, String area) {
        return conversationRepository.save(new ChatConversation(owner, area));
    }

    /** The member's own chat about a todo of their household. The first time, it starts. */
    public ChatConversation conversationAboutTodo(AppUser owner, UUID todoId) {
        return conversationRepository.findFirstByOwnerAndTodoIdOrderByUpdatedAtDesc(owner, todoId)
                .orElseGet(() -> conversationRepository.save(ChatConversation.about(todoOf(owner, todoId), owner)));
    }

    private Todo todoOf(AppUser member, UUID todoId) {
        return Optional.ofNullable(member.getFamilyGroup())
                .flatMap(household -> todoRepository.findByIdAndHousehold(todoId, household))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such todo"));
    }

    public Optional<ChatConversation> lastTaskOf(AppUser owner, ChatTask task) {
        return conversationRepository.findFirstByOwnerAndTaskOrderByUpdatedAtDesc(owner, task);
    }

    public List<ChatConversation> conversationsOf(AppUser owner) {
        return conversationRepository.findAllByOwnerOrderByUpdatedAtDesc(owner);
    }

    public ChatConversation conversationOf(AppUser owner, UUID conversationId) {
        return conversationRepository.findByIdAndOwner(conversationId, owner)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such chat"));
    }

    @Transactional
    public void markSeen(AppUser owner, UUID conversationId) {
        Instant now = Instant.now();
        conversationOf(owner, conversationId).getMessages().forEach(message -> message.seen(now));
    }

    /**
     * Adds the member's message, with its photos, and a pending reply. The agent is asked only after the
     * commit, so the reply worker always finds the pending reply.
     */
    @Transactional
    public ChatConversation send(AppUser member, UUID conversationId, String text, List<Photo> photos) {
        ChatConversation conversation = conversationOf(member, conversationId);
        String agentText = conversation.isUnknownToAgent() ? guides.forChat(text, conversation.getArea()) : text;
        return send(member, conversation, text, photos, agentText,
                Duration.ofSeconds(properties.getMaxReplyWaitSeconds()));
    }

    /**
     * Starts a chat in which the server, for the member, gives the agent a task. The member sees shownText,
     * and the agent gets agentText.
     */
    @Transactional
    public ChatConversation startTask(AppUser member, ChatTask task, String shownText, String agentText,
                                      Duration maxWait) {
        return startTask(member, task, null, shownText, agentText, maxWait);
    }

    /** As {@link #startTask(AppUser, ChatTask, String, String, Duration)}, in a chat of the area. */
    @Transactional
    public ChatConversation startTask(AppUser member, ChatTask task, String area, String shownText, String agentText,
                                      Duration maxWait) {
        ChatConversation conversation = conversationRepository.save(new ChatConversation(member, area, task));
        return send(member, conversation, shownText, List.of(), agentText, maxWait);
    }

    private ChatConversation send(AppUser member, ChatConversation conversation, String shownText, List<Photo> photos,
                                  String agentText, Duration maxWait) {
        agents.requireAgentFor(member);
        if (conversation.isAwaitingReply()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hestia is still replying to your last message");
        }

        String likes = conversation.isUnknownToAgent()
                ? preferences.forTaskOf(member)
                : preferences.changedSince(conversation.getUpdatedAt(), member);
        ChatMessage memberMessage = messageRepository.save(conversation.addMemberMessage(shownText));
        String aboutPictures = pictures.attach(memberMessage, photos);
        ChatMessage pendingReply = messageRepository.save(conversation.addPendingAgentReply());

        AgentRequest request = new AgentRequest(
                member.getFamilyGroup().getUuid(),
                pendingReply.getId(),
                conversation.a2aContextId(),
                "hestia-msg-" + memberMessage.getId(),
                likes + webAnswers.newToAgent(conversation) + webJobs.newsForAgent(conversation)
                        + (conversation.isUnknownToAgent() ? withChatContext(member, conversation, agentText) : agentText)
                        + aboutPictures + chatIdForJobs(conversation),
                maxWait);
        AfterCommit.run(() -> agentReplyWorker.fetchReplyLater(request));
        return conversation;
    }

    /**
     * The agent sees each conversation as a new session, so it is told who is asking until it first replies.
     * A chat in an area that the agent made also carries that area's name and purpose.
     */
    private String withChatContext(AppUser member, ChatConversation conversation, String text) {
        String about = conversation.getTodoId() == null
                ? "Area: " + areaContext(member, conversation.getArea())
                : "About the todo %s, “%s”".formatted(conversation.getTodoId(), conversation.getTitle());
        return "[Hestia app chat. Member: %s. %s.]%n%n%s"
                .formatted(member.getPublicDetails().getName(), about, text);
    }

    /**
     * The key with which the agent starts a web job for this chat. No other session gets it, so the server knows who
     * asks. The agent gets none for a task of the server, because there no member asks for anything.
     */
    private String chatIdForJobs(ChatConversation conversation) {
        boolean canStartJobs = !conversation.isDoingServersTask() && webJobs.hasRunner(conversation.getOwner().getFamilyGroup().getUuid());
        return canStartJobs ? "%n%n[chatId: %s]".formatted(conversation.getId()) : "";
    }

    private String areaContext(AppUser member, String area) {
        if (area == null) {
            return "none";
        }
        if (member.getFamilyGroup() == null) {
            return area;
        }
        return customAreaRepository.findByHouseholdAndKey(member.getFamilyGroup(), area)
                .map(custom -> "%s, which you made: %s. Its purpose: %s".formatted(area, custom.getName(), custom.getPurpose().replaceAll("\\.+$", "")))
                .orElse(area);
    }
}
