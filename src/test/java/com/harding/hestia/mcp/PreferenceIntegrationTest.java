package com.harding.hestia.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.chat.ChatTask;
import com.harding.hestia.entity.mail.MailTriage;
import com.harding.hestia.entity.preference.Preference;
import com.harding.hestia.entity.review.DailyReview;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.*;
import com.harding.hestia.service.agent.A2aClient;
import com.harding.hestia.service.agent.A2aTask;
import com.harding.hestia.service.agent.AgentTokenService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mockingDetails;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * How Hestia learns what Alex and Sam like. The agent is a mock that calls the real MCP tools. Not transactional: the
 * tools and the replies run on other threads.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PreferenceIntegrationTest extends BaseControllerTest {

    private static final Map<String, Object> NO_MUSHROOMS = Map.of("topic", "meals.mushrooms",
            "text", "No mushrooms in meals.", "basis", "Alex said so in a chat");

    @MockitoBean
    private A2aClient agent;

    @Autowired
    private AgentTokenService agentTokenService;
    @Autowired
    private AgentTokenRepository agentTokens;
    @Autowired
    private PreferenceRepository preferences;
    @Autowired
    private ChatConversationRepository chats;
    @Autowired
    private MailTriageRepository triages;
    @Autowired
    private DailyReviewRepository reviews;
    @Value("${server.servlet.context-path:}")
    private String contextPath;

    private FamilyGroup household;
    private AppUser alex;
    private AppUser sam;
    private McpTestClient tools;

    @BeforeEach
    void aHouseholdWithAnAgent() {
        super.baseSetUp();
        household = createTestFamilyGroup("Harding");
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", household);
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", household);
        tools = new McpTestClient("http://localhost:" + port, contextPath + "/mcp",
                agentTokenService.issue(alex, AgentTokenClass.MAIN).secret(), objectMapper);
    }

    @AfterEach
    void removeHousehold() {
        tools.close();
        preferences.deleteAll(preferences.findAllByHouseholdOrderByCreatedAt(household));
        reviews.deleteAll(reviews.findAllByHousehold(household));
        for (AppUser member : List.of(alex, sam)) {
            triages.deleteAll(triages.findTop50ByMemberOrderByStartedAtDesc(member));
            chats.deleteAll(chats.findAllByOwnerOrderByUpdatedAtDesc(member));
        }
        agentTokens.deleteAll(agentTokens.findAllByHouseholdOrderByCreatedAt(household));
        appUserRepository.deleteAll(List.of(alex, sam));
        familyGroupRepository.delete(household);
    }

    // --- what a member says

    @Test
    void whatAMemberSaysInAChatHoldsInTheNextChatOfEachMember() throws Exception {
        UUID chat = send(alex, "We don't eat mushrooms", () -> tools.call("save_preference", NO_MUSHROOMS));

        mockMvc.perform(authenticatedGet("/chat/conversations/" + chat, alex))
                .andExpect(jsonPath("$.messages[1].steps[0]").value("Remembered “No mushrooms in meals.”"));
        send(sam, "What can we cook?", () -> { });

        assertThat(lastTask()).startsWith("[What the members like]").contains("- Household: No mushrooms in meals.");
    }

    @Test
    void aNewPreferenceReplacesTheOldOneOnItsTopic() throws Exception {
        send(alex, "No mushrooms", () -> tools.call("save_preference", NO_MUSHROOMS));
        send(alex, "Mushrooms are fine now", () -> tools.call("save_preference", Map.of("topic", "meals.mushrooms",
                "text", "Mushrooms are fine.", "basis", "Alex said so in a chat")));

        assertThat(kept()).containsExactly("Mushrooms are fine.");
    }

    @Test
    void aPreferenceForOneMemberDoesNotExistForTheOthers() throws Exception {
        send(alex, "Keep your answers short", () -> {
            assertThat(refusal(ownOf("Sam"))).startsWith("member can only be the member who asks");
            tools.call("save_preference", ownOf("Alex"));
        });
        String id = preferences.findAllByHouseholdOrderByCreatedAt(household).getFirst().getId().toString();

        mockMvc.perform(authenticatedGet("/preferences", sam)).andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(authenticatedDelete("/preferences/" + id, sam)).andExpect(status().isNotFound());
        send(sam, "Hello", () -> assertThat(tools.call("list_preferences", Map.of())).isEmpty());
        assertThat(lastTask()).doesNotContain("Short answers");
    }

    @Test
    void anOpenChatHearsOfAChangeOnce() throws Exception {
        UUID chat = send(alex, "Hello", () -> { });
        send(alex, "No mushrooms", () -> tools.call("save_preference", NO_MUSHROOMS));

        sendTo(chat, alex, "And now?", () -> { });
        assertThat(lastTask()).contains("No mushrooms in meals.").endsWith("And now?");
        sendTo(chat, alex, "Thanks", () -> { });
        assertThat(lastTask()).isEqualTo("Thanks");

        remove(onlyId());
        sendTo(chat, alex, "Ideas?", () -> { });
        assertThat(lastTask()).contains("Nothing now. Forget the earlier ones.").doesNotContain("mushrooms");
    }

    // --- what an email could say

    @Test
    void aChatThatSawMailOnlySuggestsAndAMemberAccepts() throws Exception {
        UUID chat = send(alex, "Look in my mail", () -> {
            tools.callTool("search_mail", Map.of("query", "tesco"));
            assertThat(tools.call("save_preference", NO_MUSHROOMS).get("status").asText()).isEqualTo("SUGGESTED");
        });
        sendTo(chat, alex, "Thanks", () -> assertThat(tools.call("save_preference", Map.of("topic", "meals.fish",
                "text", "No fish.", "basis", "Alex said so")).get("status").asText())
                .as("the mail stays in the chat").isEqualTo("SUGGESTED"));
        assertThat(kept()).isEmpty();
        send(sam, "Hello", () -> { });
        assertThat(lastTask()).doesNotContain("No mushrooms in meals.");

        mockMvc.perform(authenticatedPost("/preferences/" + onlyIdOf("meals.mushrooms") + "/accept", sam))
                .andExpect(jsonPath("$.status").value("KEPT"));

        assertThat(kept()).containsExactly("No mushrooms in meals.");
    }

    @Test
    void twoChatsAtOnceOnlySuggestBecauseTheCallCanBeFromEither() throws Exception {
        ChatConversation other = new ChatConversation(sam, null, ChatTask.DISCOVERY);
        other.addMemberMessage("Look for our cars");
        other.addPendingAgentReply();
        chats.save(other);

        send(alex, "No mushrooms", () -> assertThat(tools.call("save_preference", NO_MUSHROOMS).get("status").asText()).isEqualTo("SUGGESTED"));
    }

    @Test
    void withNoMemberInAChatNothingIsKept() {
        assertThat(refusal(NO_MUSHROOMS)).startsWith("No member tells you this now");

        triages.save(new MailTriage(alex, 1, Instant.now()));

        assertThat(refusal(NO_MUSHROOMS)).startsWith("No member is here to ask for this");
    }

    // --- what the daily review sees

    @Test
    void aReviewSuggestsOnePreferenceAndNeverOneThatAMemberTurnedDown() throws Exception {
        aReviewRuns(LocalDate.now().minusDays(1));
        assertThat(tools.call("save_preference", NO_MUSHROOMS).get("status").asText()).isEqualTo("SUGGESTED");
        assertThat(refusal(Map.of("topic", "meals.fish", "text", "No fish.", "basis", "You removed it 3 times")))
                .startsWith("A review suggests one preference at most");

        remove(onlyId());
        mockMvc.perform(authenticatedGet("/preferences", alex)).andExpect(jsonPath("$", hasSize(0)));

        assertThat(refusal(NO_MUSHROOMS)).startsWith("A member does not want this");
        assertThat(preferences.findAllByHouseholdOrderByCreatedAt(household).getFirst().getText()).as("only the topic stays").isNull();
    }

    // --- in the app

    @Test
    void aMemberCorrectsAPreference() throws Exception {
        send(alex, "No mushrooms", () -> tools.call("save_preference", NO_MUSHROOMS));

        mockMvc.perform(authenticatedPut("/preferences/" + onlyId(), sam).content("{\"text\": \"Only cooked\\nmushrooms.\"}"))
                .andExpect(jsonPath("$.text").value("Only cooked mushrooms."))
                .andExpect(jsonPath("$.basis").value("Sam wrote this"));
        mockMvc.perform(authenticatedPut("/preferences/" + onlyId(), sam).content("{\"text\": \"See https://example.com\"}"))
                .andExpect(status().isBadRequest());
    }

    // --- helpers

    private UUID send(AppUser member, String text, Runnable work) throws Exception {
        String response = mockMvc.perform(authenticatedPost("/chat/conversations", member).content("{}"))
                .andReturn().getResponse().getContentAsString();
        UUID chat = UUID.fromString(objectMapper.readTree(response).path("id").asText());
        sendTo(chat, member, text, work);
        return chat;
    }

    /** Sends a message, and the agent does the work before it replies. A failed check in the work fails the test. */
    private void sendTo(UUID chat, AppUser member, String text, Runnable work) throws Exception {
        Throwable[] failure = new Throwable[1];
        given(agent.sendMessage(any(), any(), any(), any())).willAnswer(call -> {
            try {
                work.run();
            } catch (Throwable e) {
                failure[0] = e;
            }
            return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", "Done.");
        });
        mockMvc.perform(authenticatedPost("/chat/conversations/" + chat + "/messages", member).content(toJson(Map.of("text", text))))
                .andExpect(status().isOk());
        await().atMost(Duration.ofSeconds(10)).until(() -> !conversation(chat, member).path("awaitingReply").asBoolean());
        if (failure[0] != null) {
            throw new AssertionError("The agent's work failed", failure[0]);
        }
    }

    private JsonNode conversation(UUID chat, AppUser member) throws Exception {
        return objectMapper.readTree(mockMvc.perform(authenticatedGet("/chat/conversations/" + chat, member))
                .andReturn().getResponse().getContentAsString());
    }

    private String lastTask() {
        return mockingDetails(agent).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals("sendMessage"))
                .map(call -> call.<String>getArgument(3)).reduce((first, last) -> last).orElseThrow();
    }

    private void aReviewRuns(LocalDate day) {
        reviews.save(new DailyReview(household, day, "{}", Instant.now().minusSeconds(1)));
    }

    private void remove(String id) throws Exception {
        mockMvc.perform(authenticatedDelete("/preferences/" + id, alex)).andExpect(status().isNoContent());
    }

    private String onlyId() {
        assertThat(preferences.findAllByHouseholdOrderByCreatedAt(household)).hasSize(1);
        return onlyIdOf("meals.mushrooms");
    }

    private String onlyIdOf(String topic) {
        return preferences.findAllByHouseholdOrderByCreatedAt(household).stream()
                .filter(preference -> preference.getTopic().equals(topic)).findFirst().orElseThrow().getId().toString();
    }

    private List<String> kept() {
        return preferences.findAllByHouseholdOrderByCreatedAt(household).stream()
                .filter(preference -> preference.is(Preference.Status.KEPT))
                .map(Preference::getText).toList();
    }

    private static Map<String, Object> ownOf(String member) {
        return Map.of("topic", "chat.length", "text", "Short answers.", "basis", member + " said so in a chat", "member", member);
    }

    private String refusal(Map<String, Object> preference) {
        var result = tools.callTool("save_preference", preference);
        assertThat(result.isError()).isTrue();
        return McpTestClient.textOf(result);
    }
}
