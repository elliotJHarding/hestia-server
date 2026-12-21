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
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.after;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A member's registered phones hear when a chat reply finishes, with the push service mocked.
 * Not transactional: the reply comes on another thread.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PushNotificationsIntegrationTest extends BaseControllerTest {

    private static final int REPLY_WAIT_MS = 5_000;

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
        alex = createTestUser(uniqueEmail("alex"), "Alex");
        phone = "fcm-" + UUID.randomUUID();
        given(pushSender.send(any(), any())).willReturn(Set.of());
    }

    @Test
    void aFinishedReplyNotifiesTheMembersPhoneWithoutTheReplyText() throws Exception {
        given(a2aClient.sendMessage(any(), any(), any())).willReturn(completed("Your renewal is on 14 Jan."));
        register(alex, phone);

        UUID chat = chatWith(alex, "When is our renewal?");

        verify(pushSender, timeout(REPLY_WAIT_MS)).send(List.of(phone),
                new PushMessage("Hestia", "Hestia replied in “When is our renewal?”", Map.of("conversationId", chat.toString())));
    }

    @Test
    void aFailedReplyAlsoNotifiesTheMember() throws Exception {
        given(a2aClient.sendMessage(any(), any(), any())).willThrow(new AgentUnavailableException("connection refused"));
        register(alex, phone);

        UUID chat = chatWith(alex, "Hello");

        verify(pushSender, timeout(REPLY_WAIT_MS)).send(List.of(phone),
                new PushMessage("Hestia", "Hestia could not reply in “Hello”", Map.of("conversationId", chat.toString())));
    }

    @Test
    void aPhoneThatAnotherMemberSignsInOnNotifiesOnlyThatMember() throws Exception {
        given(a2aClient.sendMessage(any(), any(), any())).willReturn(completed("Hi."));
        AppUser sam = createTestUser(uniqueEmail("sam"), "Sam");
        register(alex, phone);
        register(sam, phone);

        chatWith(alex, "Hello");

        verify(pushSender, after(1_000).never()).send(any(), any());
    }

    @Test
    void aTokenThatFcmNoLongerKnowsIsForgotten() throws Exception {
        given(a2aClient.sendMessage(any(), any(), any())).willReturn(completed("Hi."));
        given(pushSender.send(any(), any())).willReturn(Set.of(phone));
        register(alex, phone);

        chatWith(alex, "Hello");

        verify(pushSender, timeout(REPLY_WAIT_MS)).send(any(), any());
        assertThat(devices.findByToken(phone)).isEmpty();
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
        mockMvc.perform(authenticatedPost("/chat/conversations/" + chat + "/messages", member)
                        .content(toJson(Map.of("text", text))))
                .andExpect(status().isOk());
        return chat;
    }

    private static A2aTask completed(String text) {
        return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", text);
    }
}
