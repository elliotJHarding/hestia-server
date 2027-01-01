package com.harding.hestia.controller;

import com.harding.hestia.util.TestAgents;
import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.mail.MailAccess;
import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.mail.MailProviderKind;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.MailAccessRepository;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.service.agent.A2aClient;
import com.harding.hestia.service.agent.A2aTask;
import com.harding.hestia.service.discovery.DiscoveryService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A member starts a discovery of their inbox, and the server works through the areas one at a time, with the
 * A2A client mocked. Not transactional: the server asks the agent after the commit, on another thread.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DiscoveryControllerIntegrationTest extends BaseControllerTest {

    @MockitoBean
    private A2aClient a2aClient;

    @Autowired
    private MailConnectionRepository mailConnections;

    @Autowired
    private MailAccessRepository mailAccesses;

    @Autowired
    private DiscoveryService discoveryService;

    @Autowired
    private TestAgents agents;

    private AppUser sam;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", createTestFamilyGroup("Harding"));
        given(a2aClient.sendMessage(any(), any(), any(), any()))
                .willReturn(completed("Found 1 car."));
    }

    @Test
    void aRunHasOneStepForEachAreaWithADiscoveryGuideAndStartsTheFirst() throws Exception {
        connectInbox(sam);

        mockMvc.perform(authenticatedPost("/discovery", sam))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.steps[*].area").value(contains("cars", "insurance", "house", "bills", "holidays")))
                .andExpect(jsonPath("$.steps[0].name").value("Cars"))
                .andExpect(jsonPath("$.steps[0].status").value("WORKING"))
                .andExpect(jsonPath("$.steps[0].conversationId").exists())
                .andExpect(jsonPath("$.steps[1].status").value("WAITING"))
                .andExpect(jsonPath("$.steps[1].conversationId").doesNotExist());

        verify(a2aClient, timeout(5_000)).sendMessage(any(), anyString(), anyString(), argThat(text -> allOf(
                startsWith("[Hestia app chat. Member: Sam. Area: cars.]"),
                containsString("Discovery task for the Cars area (guide topic \"cars\")"),
                containsString("Give search_mail member \"Sam\""),
                containsString("Use at most 12 searches and 40 reads"),
                containsString("[Hestia guide: discovery]"),
                containsString("[Hestia guide: cars]")).matches(text)));
    }

    @Test
    void aHouseholdWithNoAgentCannotStart() throws Exception {
        connectInbox(sam);
        agents.takeFrom(sam.getFamilyGroup());

        mockMvc.perform(authenticatedPost("/discovery", sam)).andExpect(status().isConflict());

        verifyNoInteractions(a2aClient);
    }

    @Test
    void eachStepIsAChatInItsAreaThatTheMemberSees() throws Exception {
        connectInbox(sam);
        String chatId = start(sam).path("steps").get(0).path("conversationId").asText();

        mockMvc.perform(authenticatedGet("/chat/conversations/" + chatId, sam))
                .andExpect(jsonPath("$.area").value("cars"))
                .andExpect(jsonPath("$.messages[0].text").value("Look through my inbox and fill in Cars."));
    }

    @Test
    void theNextStepWaitsWhileTheStepBeforeItWorks() throws Exception {
        CountDownLatch agentIsReplying = new CountDownLatch(1);
        given(a2aClient.sendMessage(any(), any(), any(), any())).willAnswer(call -> {
            agentIsReplying.await(5, TimeUnit.SECONDS);
            return completed("Found 1 car.");
        });
        connectInbox(sam);
        try {
            start(sam);

            discoveryService.advanceAll();

            assertThat(stepStatus(1)).isEqualTo("WAITING");
        } finally {
            agentIsReplying.countDown();
        }
    }

    @Test
    void theNextStepStartsAfterTheStepBeforeItFinishes() throws Exception {
        connectInbox(sam);
        start(sam);
        awaitStepStatus(0, "DONE");

        discoveryService.advanceAll();

        // The agent mock replies at once, so the step can already be DONE: it has started.
        assertThat(stepStatus(1)).isNotEqualTo("WAITING");
        verify(a2aClient, timeout(5_000)).sendMessage(any(), eq("hestia-chat-" + stepConversation(1)), anyString(),
                argThat(text -> text.contains("Discovery task for the Insurance area")));
    }

    @Test
    void aStepWaitsWhileTheHouseholdsMailLimitHasNoRoomForItAndTheMembersChats() throws Exception {
        connectInbox(sam);
        // 60 searches an hour: 39 used leaves 21, one less than a step (12) and the members' share (10).
        IntStream.range(0, 39).forEach(i -> mailAccesses.save(MailAccess.search(sam, UUID.randomUUID(), "q" + i, 0)));

        mockMvc.perform(authenticatedPost("/discovery", sam))
                .andExpect(jsonPath("$.steps[0].status").value("WAITING"));

        verifyNoInteractions(a2aClient);
    }

    @Test
    void aMemberCannotStartASecondRunWhileOneIsUnfinished() throws Exception {
        connectInbox(sam);
        start(sam);

        mockMvc.perform(authenticatedPost("/discovery", sam)).andExpect(status().isConflict());
    }

    @Test
    void theStatusHasNoStepsUntilTheMemberStartsARun() throws Exception {
        mockMvc.perform(authenticatedGet("/discovery", sam))
                .andExpect(jsonPath("$.inboxConnected").value(false))
                .andExpect(jsonPath("$.steps").isEmpty())
                .andExpect(jsonPath("$.lastRunAt").doesNotExist());
        connectInbox(sam);
        start(sam);

        mockMvc.perform(authenticatedGet("/discovery", sam))
                .andExpect(jsonPath("$.inboxConnected").value(true))
                .andExpect(jsonPath("$.steps.length()").value(5))
                .andExpect(jsonPath("$.lastRunAt").exists());
    }

    @Test
    void aMemberWithNoConnectedInboxIsRefused() throws Exception {
        mockMvc.perform(authenticatedPost("/discovery", sam)).andExpect(status().isConflict());

        verifyNoInteractions(a2aClient);
    }

    @Test
    void aMemberWithNoHouseholdIsRefused() throws Exception {
        AppUser alex = createTestUser(uniqueEmail("alex"), "Alex");
        connectInbox(alex);

        mockMvc.perform(authenticatedPost("/discovery", alex)).andExpect(status().isConflict());

        verifyNoInteractions(a2aClient);
    }

    private void connectInbox(AppUser member) {
        mailConnections.save(new MailConnection(member, MailProviderKind.GMAIL, member.getEmail()));
    }

    private JsonNode start(AppUser member) throws Exception {
        return objectMapper.readTree(mockMvc.perform(authenticatedPost("/discovery", member))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
    }

    private static A2aTask completed(String reply) {
        return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", reply);
    }

    private JsonNode step(int position) throws Exception {
        return objectMapper.readTree(mockMvc.perform(authenticatedGet("/discovery", sam))
                .andReturn().getResponse().getContentAsString()).path("steps").get(position);
    }

    private String stepStatus(int position) throws Exception {
        return step(position).path("status").asText();
    }

    private String stepConversation(int position) throws Exception {
        return step(position).path("conversationId").asText();
    }

    /** The agent's reply arrives on another thread, so a step finishes a moment after it starts. */
    private void awaitStepStatus(int position, String expected) throws Exception {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(5));
        while (!stepStatus(position).equals(expected) && Instant.now().isBefore(deadline)) {
            Thread.sleep(50);
        }
        assertThat(stepStatus(position)).isEqualTo(expected);
    }
}
