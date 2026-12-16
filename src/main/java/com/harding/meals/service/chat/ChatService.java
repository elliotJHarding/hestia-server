package com.harding.meals.service.chat;

import com.harding.meals.entity.chat.ChatConversation;
import com.harding.meals.entity.chat.ChatMessage;
import com.harding.meals.entity.user.AppUser;
import com.harding.meals.repository.ChatConversationRepository;
import com.harding.meals.repository.ChatMessageRepository;
import com.harding.meals.service.chat.AgentReplyWorker.AgentRequest;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

@Service
public class ChatService {

    private final ChatConversationRepository conversationRepository;
    private final ChatMessageRepository messageRepository;
    private final AgentReplyWorker agentReplyWorker;

    public ChatService(ChatConversationRepository conversationRepository,
                       ChatMessageRepository messageRepository,
                       AgentReplyWorker agentReplyWorker) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.agentReplyWorker = agentReplyWorker;
    }

    public ChatConversation startConversation(AppUser owner, String area) {
        return conversationRepository.save(new ChatConversation(owner, area));
    }

    public List<ChatConversation> conversationsOf(AppUser owner) {
        return conversationRepository.findAllByOwnerOrderByUpdatedAtDesc(owner);
    }

    public ChatConversation conversationOf(AppUser owner, UUID conversationId) {
        return conversationRepository.findByIdAndOwner(conversationId, owner)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "No such chat"));
    }

    /**
     * Adds the member's message and a pending reply. The agent is asked only after the
     * commit, so the reply worker always finds the pending reply.
     */
    @Transactional
    public ChatConversation send(AppUser member, UUID conversationId, String text) {
        ChatConversation conversation = conversationOf(member, conversationId);
        if (conversation.isAwaitingReply()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Hestia is still replying to your last message");
        }

        String agentText = conversation.isUnknownToAgent() ? withChatContext(member, conversation, text) : text;
        ChatMessage memberMessage = messageRepository.save(conversation.addMemberMessage(text));
        ChatMessage pendingReply = messageRepository.save(conversation.addPendingAgentReply());

        AgentRequest request = new AgentRequest(
                pendingReply.getId(),
                conversation.a2aContextId(),
                "hestia-msg-" + memberMessage.getId(),
                agentText);
        afterCommit(() -> agentReplyWorker.fetchReplyLater(request));
        return conversation;
    }

    /** The agent sees each conversation as a new session, so it is told who is asking until it first replies. */
    private static String withChatContext(AppUser member, ChatConversation conversation, String text) {
        String area = conversation.getArea() != null ? conversation.getArea() : "none";
        return "[Hestia app chat. Member: %s. Area: %s.]%n%n%s"
                .formatted(member.getPublicDetails().getName(), area, text);
    }

    private static void afterCommit(Runnable action) {
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                action.run();
            }
        });
    }
}
