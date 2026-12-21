package com.harding.hestia.service.chat;

import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatReplyStep;
import com.harding.hestia.repository.ChatMessageRepository;
import com.harding.hestia.repository.ChatReplyStepRepository;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static java.util.stream.Collectors.groupingBy;
import static java.util.stream.Collectors.mapping;
import static java.util.stream.Collectors.toList;

/**
 * The steps the agent takes while a member waits for its reply.
 * <p>
 * A tool call names the household, not the chat, so a step goes to every reply that the household waits for.
 * That is correct while one chat at a time waits for a reply.
 */
@Service
public class ReplySteps {

    private final ChatMessageRepository messageRepository;
    private final ChatReplyStepRepository stepRepository;

    public ReplySteps(ChatMessageRepository messageRepository, ChatReplyStepRepository stepRepository) {
        this.messageRepository = messageRepository;
        this.stepRepository = stepRepository;
    }

    public void record(UUID householdId, String text) {
        messageRepository.findPendingRepliesOfHousehold(householdId)
                .forEach(reply -> stepRepository.save(new ChatReplyStep(reply, text)));
    }

    /** The step texts of each reply in the conversation, by reply id, oldest first. */
    public Map<Long, List<String>> of(ChatConversation conversation) {
        return stepRepository.findAllByReply_ConversationOrderById(conversation).stream()
                .collect(groupingBy(ChatReplyStep::getReplyId, mapping(ChatReplyStep::getText, toList())));
    }
}
