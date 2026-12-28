package com.harding.hestia.controller;

import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.PushDeviceRepository;
import com.harding.hestia.service.agent.A2aClient;
import com.harding.hestia.service.agent.A2aTask;
import com.harding.hestia.service.agent.AgentUnavailableException;
import com.harding.hestia.service.push.PushMessage;
import com.harding.hestia.service.push.PushSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A member's registered phones hear when a chat reply finishes that no screen showed, with the push service mocked.
 * Not transactional: the reply comes on another thread.
 */
@TestPropertySource(properties = "hestia.push.reply-unseen-after-ms=1000")
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PushNotificationsIntegrationTest extends BaseControllerTest {

    private static final int PUSH_WAIT_MS = 6_000;
    /** Longer than the wait for a screen, which is a second here. */
    private static final int NO_PUSH_MS = 2_500;

    @MockitoBean
    private A2aClient a2aClient;

    @MockitoBean
    private PushSender pushSender;

    @Autowired
    private PushDeviceRepository devices;

    private AppUser alex;
    private String phone;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", createTestFamilyGroup("Alex"));
        phone = "fcm-" + UUID.randomUUID();
        given(pushSender.send(any(), any())).willReturn(Set.of());
    }

    @Test
    void aReplyNotifiesTheMembersPhoneWithTheAnswerToTheLatestQuestion() throws Exception {
        agentReplies("Hi Alex.");
        UUID chat = chatWith(alex, "Hello");
        awaitReply(chat);
        register(alex, phone);
        agentReplies("Your **car insurance** renews on 14 January. The [policy](https://example.com) is with Aviva.");

        send(alex, chat, "When is our renewal?");

        verify(pushSender, timeout(PUSH_WAIT_MS)).send(List.of(phone),
                notice(chat, "When is our renewal?", "Your car insurance renews on 14 January."));
    }

    @Test
    void aFailedReplyNamesTheQuestionThatHasNoAnswer() throws Exception {
        given(a2aClient.sendMessage(any(), any(), any(), any())).willThrow(new AgentUnavailableException("connection refused"));
        register(alex, phone);

        UUID chat = chatWith(alex, "Hello");

        verify(pushSender, timeout(PUSH_WAIT_MS)).send(List.of(phone), notice(chat, "Hestia could not answer", "Hello"));
    }

    @Test
    void aReplyThatAScreenShowedSendsNoNotification() throws Exception {
        agentReplies("Your renewal is on 14 January.");
        register(alex, phone);
        UUID chat = chatWith(alex, "When is our renewal?");
        awaitReply(chat);

        mockMvc.perform(authenticatedPost("/chat/conversations/" + chat + "/seen", alex)).andExpect(status().isNoContent());

        verify(pushSender, after(NO_PUSH_MS).never()).send(any(), any());
    }

    @Test
    void aChatThatWasOpenBeforeTheReplyCameStillNotifies() throws Exception {
        CountDownLatch agentMayReply = new CountDownLatch(1);
        given(a2aClient.sendMessage(any(), any(), any(), any())).willAnswer(call -> {
            agentMayReply.await();
            return completed("Your renewal is on 14 January.");
        });
        register(alex, phone);
        UUID chat = chatWith(alex, "When is our renewal?");

        mockMvc.perform(authenticatedPost("/chat/conversations/" + chat + "/seen", alex)).andExpect(status().isNoContent());
        agentMayReply.countDown();

        verify(pushSender, timeout(PUSH_WAIT_MS)).send(eq(List.of(phone)), any());
    }

    @Test
    void aMemberCannotMarkAnotherMembersChatAsSeen() throws Exception {
        agentReplies("Hi.");
        UUID chat = chatWith(alex, "Hello");
        AppUser sam = createTestUser(uniqueEmail("sam"), "Sam");

        mockMvc.perform(authenticatedPost("/chat/conversations/" + chat + "/seen", sam)).andExpect(status().isNotFound());
    }

    @Test
    void aPhoneThatAnotherMemberSignsInOnNotifiesOnlyThatMember() throws Exception {
        agentReplies("Hi.");
        AppUser sam = createTestUser(uniqueEmail("sam"), "Sam");
        register(alex, phone);
        register(sam, phone);

        chatWith(alex, "Hello");

        verify(pushSender, after(NO_PUSH_MS).never()).send(any(), any());
    }

    @Test
    void aTokenThatFcmNoLongerKnowsIsForgotten() throws Exception {
        agentReplies("Hi.");
        given(pushSender.send(any(), any())).willReturn(Set.of(phone));
        register(alex, phone);

        chatWith(alex, "Hello");

        await().atMost(Duration.ofMillis(PUSH_WAIT_MS))
                .untilAsserted(() -> assertThat(devices.findByToken(phone)).isEmpty());
    }

    @Test
    void aDeviceNeedsAToken() throws Exception {
        mockMvc.perform(authenticatedPut("/push/devices", alex).content("{\"token\": \" \"}"))
                .andExpect(status().isBadRequest());
    }

    private void register(AppUser member, String token) throws Exception {
        mockMvc.perform(authenticatedPut("/push/devices", member).content(toJson(Map.of("token", token))))
                .andExpect(status().isNoContent());
    }

    private UUID chatWith(AppUser member, String text) throws Exception {
        String response = mockMvc.perform(authenticatedPost("/chat/conversations", member).content("{}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        UUID chat = UUID.fromString(objectMapper.readTree(response).path("id").asText());
        send(member, chat, text);
        return chat;
    }

    private void send(AppUser member, UUID chat, String text) throws Exception {
        mockMvc.perform(authenticatedPost("/chat/conversations/" + chat + "/messages", member)
                        .content(toJson(Map.of("text", text))))
                .andExpect(status().isOk());
    }

    private void awaitReply(UUID chat) throws Exception {
        long deadline = System.currentTimeMillis() + PUSH_WAIT_MS;
        while (isAwaitingReply(chat)) {
            assertThat(System.currentTimeMillis()).as("the reply came in time").isLessThan(deadline);
            Thread.sleep(50);
        }
    }

    private boolean isAwaitingReply(UUID chat) throws Exception {
        String response = mockMvc.perform(authenticatedGet("/chat/conversations/" + chat, alex))
                .andReturn().getResponse().getContentAsString();
        return objectMapper.readTree(response).path("awaitingReply").asBoolean();
    }

    private void agentReplies(String text) {
        given(a2aClient.sendMessage(any(), any(), any(), any())).willReturn(completed(text));
    }

    private static PushMessage notice(UUID chat, String title, String body) {
        String tag = "chat-" + chat;
        return new PushMessage(title, body, Map.of("conversationId", chat.toString(), "tag", tag), tag);
    }

    private static A2aTask completed(String text) {
        return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", text);
    }
}
