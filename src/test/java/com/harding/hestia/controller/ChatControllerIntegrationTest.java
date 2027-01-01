package com.harding.hestia.controller;

import com.harding.hestia.util.TestAgents;
import static org.mockito.Mockito.verifyNoInteractions;
import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.repository.ChatConversationRepository;
import com.harding.hestia.service.chat.AgentReplyWorker;
import com.harding.hestia.service.chat.ChatService;
import com.harding.hestia.service.area.TodoService;
import com.harding.hestia.dto.area.AreaDtos.TodoInput;
import com.harding.hestia.dto.area.AreaDtos.NewArea;
import com.harding.hestia.entity.area.AreaIcon;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.CustomAreaService;
import com.harding.hestia.service.agent.A2aClient;
import com.harding.hestia.service.agent.A2aTask;
import com.harding.hestia.service.agent.AgentUnavailableException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Chat with the agent, with the A2A client mocked.
 * Not transactional: the server asks the agent after the commit, on another thread.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class ChatControllerIntegrationTest extends BaseControllerTest {

    private static final Duration REPLY_WAIT = Duration.ofSeconds(5);

    @MockitoBean
    private A2aClient a2aClient;

    @Autowired
    private CustomAreaService customAreas;

    @Autowired
    private TodoService todos;

    @Autowired
    private ChatService chatService;

    @Autowired
    private ChatConversationRepository conversations;

    @Autowired
    private AgentReplyWorker replyWorker;

    @Autowired
    private TestAgents agents;

    private AppUser alex;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", createTestFamilyGroup("Alex"));
    }

    @Test
    void theAgentReplyReplacesThePendingReply() throws Exception {
        agentReplies("Your home insurance renews on 14 Jan.");
        UUID chat = startChat(alex, "insurance");

        send(chat, alex, "When does our home insurance renew?")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.title").value("When does our home insurance renew?"))
                .andExpect(jsonPath("$.messages[0].author").value("MEMBER"))
                .andExpect(jsonPath("$.messages[0].text").value("When does our home insurance renew?"))
                .andExpect(jsonPath("$.messages[1].author").value("AGENT"))
                .andExpect(jsonPath("$.messages[1].status").value("PENDING"));

        awaitReply(chat, alex)
                .andExpect(jsonPath("$.messages[1].status").value("COMPLETE"))
                .andExpect(jsonPath("$.messages[1].text").value("Your home insurance renews on 14 Jan."));
    }

    @Test
    void aReplyThatWasPendingWhenTheServerRestartedFailsSoThatTheMemberCanAskAgain() throws Exception {
        ChatConversation chat = new ChatConversation(alex, null);
        chat.addMemberMessage("Find our renewal");
        chat.addPendingAgentReply();
        UUID chatId = conversations.save(chat).getId();

        replyWorker.failRepliesThatAServerRestartStopped();

        mockMvc.perform(authenticatedGet("/chat/conversations/" + chatId, alex))
                .andExpect(jsonPath("$.messages[1].status").value("FAILED"))
                .andExpect(jsonPath("$.messages[1].text").value("Hestia stopped while replying. Try again."));
    }

    @Test
    void onlyTheFirstMessageTellsTheAgentWhoIsAsking() throws Exception {
        agentReplies("Noted.");
        UUID chat = startChat(alex, "insurance");

        send(chat, alex, "Find our renewal");
        awaitReply(chat, alex);
        send(chat, alex, "Thanks");
        awaitReply(chat, alex);

        String contextId = "hestia-chat-" + chat;
        verify(a2aClient).sendMessage(any(), eq(contextId), anyString(),
                firstMessage("Member: Alex. Area: insurance", "Find our renewal"));
        verify(a2aClient).sendMessage(any(), eq(contextId), anyString(), eq("Thanks"));
    }

    @Test
    void aChatInAnAreaThatTheAgentMadeTellsTheAgentWhatTheAreaIsFor() throws Exception {
        agentReplies("Noted.");
        AppUser sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", createTestFamilyGroup("Harding"));
        customAreas.create(sam.getFamilyGroup().getUuid(),
                new NewArea("pets", "Pets", AreaIcon.PAW, "Keep track of the pets.", List.of()), Actor.AGENT);
        UUID chat = startChat(sam, "pets");

        send(chat, sam, "When is Biscuit's jab?");
        awaitReply(chat, sam);

        verify(a2aClient).sendMessage(any(), anyString(), anyString(), firstMessage(
                "Member: Sam. Area: pets, which you made: Pets. Its purpose: Keep track of the pets", "When is Biscuit's jab?"));
    }

    @Test
    void aChatAboutATodoTellsTheAgentWhichOne() throws Exception {
        agentReplies("Noted.");
        AppUser sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", createTestFamilyGroup("Harding"));
        UUID todo = todos.add(sam.getFamilyGroup().getUuid(), new TodoInput("Book an eye test", null, null, null, null,
                null, null, null, null, null), Actor.member(sam)).id();
        UUID chat = chatService.conversationAboutTodo(sam, todo).getId();

        send(chat, sam, "Who did it last year?");
        awaitReply(chat, sam);

        verify(a2aClient).sendMessage(any(), anyString(), anyString(), firstMessage(
                "Member: Sam. About the todo %s, “Book an eye test”".formatted(todo), "Who did it last year?"));
    }

    @Test
    void theChatContextIsSentAgainWhenTheFirstMessageFailed() throws Exception {
        given(a2aClient.sendMessage(any(), any(), any(), any()))
                .willThrow(new AgentUnavailableException("connection refused"))
                .willReturn(completed("Hello Alex."));
        UUID chat = startChat(alex, null);

        send(chat, alex, "Hello");
        awaitReply(chat, alex);
        send(chat, alex, "Hello again");
        awaitReply(chat, alex);

        verify(a2aClient).sendMessage(any(), anyString(), anyString(),
                firstMessage("Member: Alex. Area: none", "Hello again"));
    }

    @Test
    void anUnreachableAgentGivesAFailedReply() throws Exception {
        given(a2aClient.sendMessage(any(), any(), any(), any())).willThrow(new AgentUnavailableException("connection refused"));
        UUID chat = startChat(alex, null);

        send(chat, alex, "Hello");

        awaitReply(chat, alex)
                .andExpect(jsonPath("$.messages[1].status").value("FAILED"))
                .andExpect(jsonPath("$.messages[1].text", startsWith("Your agent didn’t respond")));
    }

    @Test
    void aMemberWhoseHouseholdHasNoAgentReachesNoAgent() throws Exception {
        agents.takeFrom(alex.getFamilyGroup());
        UUID chat = startChat(alex, null);

        send(chat, alex, "What is in the inbox?").andExpect(status().isConflict());

        mockMvc.perform(authenticatedGet(chatUrl(chat), alex)).andExpect(jsonPath("$.messages.length()").value(0));
        verifyNoInteractions(a2aClient);
    }

    @Test
    void aMemberWithNoHouseholdReachesNoAgent() throws Exception {
        AppUser robin = createTestUser(uniqueEmail("robin"), "Robin");

        send(startChat(robin, null), robin, "What is in the inbox?").andExpect(status().isConflict());

        verifyNoInteractions(a2aClient);
    }

    @Test
    void aSecondMessageMustWaitForTheReply() throws Exception {
        CountDownLatch agentBusy = new CountDownLatch(1);
        given(a2aClient.sendMessage(any(), any(), any(), any())).willAnswer(invocation -> {
            agentBusy.await(REPLY_WAIT.toSeconds(), TimeUnit.SECONDS);
            return completed("Done.");
        });
        UUID chat = startChat(alex, null);

        send(chat, alex, "First");
        send(chat, alex, "Second").andExpect(status().isConflict());

        agentBusy.countDown();
        awaitReply(chat, alex).andExpect(jsonPath("$.messages.length()").value(2));
    }

    @Test
    void aMemberCannotOpenAnotherMembersChat() throws Exception {
        UUID chat = startChat(alex, null);
        AppUser sam = createTestUser(uniqueEmail("sam"), "Sam");

        mockMvc.perform(authenticatedGet(chatUrl(chat), sam)).andExpect(status().isNotFound());
        send(chat, sam, "Hello").andExpect(status().isNotFound());
    }

    /** The chat context, then the guides, then the member's words. AgentGuidesTest covers which guides. */
    private static String firstMessage(String context, String words) {
        return argThat(text -> text.startsWith("[Hestia app chat. %s.]%n%n[Hestia guide: ".formatted(context))
                && text.endsWith("[End of guide]%n%n%s".formatted(words)));
    }

    private void agentReplies(String text) {
        given(a2aClient.sendMessage(any(), any(), any(), any())).willReturn(completed(text));
    }

    private static A2aTask completed(String text) {
        return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", text);
    }

    private UUID startChat(AppUser member, String area) throws Exception {
        String body = area == null ? "{}" : "{\"area\": \"%s\"}".formatted(area);
        String response = mockMvc.perform(authenticatedPost("/chat/conversations", member).content(body))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return UUID.fromString(objectMapper.readTree(response).path("id").asText());
    }

    private ResultActions send(UUID chat, AppUser member, String text) throws Exception {
        return mockMvc.perform(authenticatedPost(chatUrl(chat) + "/messages", member)
                .content(toJson(Map.of("text", text))));
    }

    /** Polls the chat until no reply is pending, as the app does. */
    private ResultActions awaitReply(UUID chat, AppUser member) throws Exception {
        Instant deadline = Instant.now().plus(REPLY_WAIT);
        while (true) {
            ResultActions result = mockMvc.perform(authenticatedGet(chatUrl(chat), member)).andExpect(status().isOk());
            JsonNode conversation = objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
            if (!conversation.path("awaitingReply").asBoolean() || Instant.now().isAfter(deadline)) {
                return result.andExpect(jsonPath("$.awaitingReply").value(false));
            }
            Thread.sleep(50);
        }
    }

    private static String chatUrl(UUID chat) {
        return "/chat/conversations/" + chat;
    }
}
