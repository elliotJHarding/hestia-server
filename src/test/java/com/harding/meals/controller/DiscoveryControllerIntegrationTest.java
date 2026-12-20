package com.harding.meals.controller;

import com.harding.meals.base.BaseControllerTest;
import com.harding.meals.entity.mail.MailConnection;
import com.harding.meals.entity.user.AppUser;
import com.harding.meals.repository.MailConnectionRepository;
import com.harding.meals.service.agent.A2aClient;
import com.harding.meals.service.agent.A2aTask;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.hamcrest.Matchers.allOf;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.startsWith;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.timeout;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A member starts a discovery of their inbox, with the A2A client mocked.
 * Not transactional: the server asks the agent after the commit, on another thread.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DiscoveryControllerIntegrationTest extends BaseControllerTest {

    @MockitoBean
    private A2aClient a2aClient;

    @Autowired
    private MailConnectionRepository mailConnections;

    private AppUser sam;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", createTestFamilyGroup("Harding"));
        given(a2aClient.sendMessage(any(), any(), any()))
                .willReturn(new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", "Found 1 car."));
    }

    @Test
    void theMemberSeesAShortRequestAndTheAgentGetsTheBriefForTheirInbox() throws Exception {
        mailConnections.save(new MailConnection(sam, sam.getEmail()));

        mockMvc.perform(authenticatedPost("/discovery", sam))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.messages[0].author").value("MEMBER"))
                .andExpect(jsonPath("$.messages[0].text").value("Look through my inbox and fill in Cars and Insurance."))
                .andExpect(jsonPath("$.messages[1].status").value("PENDING"));

        verify(a2aClient, timeout(5_000)).sendMessage(anyString(), anyString(), argThat(text -> allOf(
                startsWith("[Hestia app chat. Member: Sam. Area: none.]"),
                containsString("fill the Cars and Insurance areas from Sam's inbox"),
                containsString("Give search_mail member \"Sam\""),
                containsString("Read hestia__guide topic discovery first")).matches(text)));
    }

    @Test
    void theStatusNamesTheLastDiscoveryOnceTheMemberStartsOne() throws Exception {
        mockMvc.perform(authenticatedGet("/discovery", sam))
                .andExpect(jsonPath("$.inboxConnected").value(false))
                .andExpect(jsonPath("$.lastConversationId").doesNotExist());
        mailConnections.save(new MailConnection(sam, sam.getEmail()));
        String chat = objectMapper.readTree(mockMvc.perform(authenticatedPost("/discovery", sam))
                .andReturn().getResponse().getContentAsString()).path("id").asText();

        mockMvc.perform(authenticatedGet("/discovery", sam))
                .andExpect(jsonPath("$.inboxConnected").value(true))
                .andExpect(jsonPath("$.lastConversationId").value(chat))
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
        mailConnections.save(new MailConnection(alex, alex.getEmail()));

        mockMvc.perform(authenticatedPost("/discovery", alex)).andExpect(status().isConflict());

        verifyNoInteractions(a2aClient);
    }
}
