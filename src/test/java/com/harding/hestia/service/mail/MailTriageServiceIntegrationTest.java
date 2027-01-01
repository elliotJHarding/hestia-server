package com.harding.hestia.service.mail;

import com.harding.hestia.dto.area.AreaDtos.AgentTodoInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.area.Todo;
import com.harding.hestia.entity.area.TodoKind;
import com.harding.hestia.entity.chat.ChatConversation;
import com.harding.hestia.entity.mail.MailTriage;
import com.harding.hestia.mcp.McpTestClient;
import com.harding.hestia.repository.ChatConversationRepository;
import com.harding.hestia.repository.TodoRepository;
import com.harding.hestia.service.agent.A2aTask;
import com.harding.hestia.service.agent.AgentTokenService;
import com.harding.hestia.service.agent.AgentUnavailableException;
import com.harding.hestia.service.area.TodoService;
import com.harding.hestia.service.push.PushMessage;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.TestPropertySource;

import java.time.Instant;
import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** What Hestia does with new mail. The triage interval is zero, so that mail does not wait. */
@TestPropertySource(properties = "hestia.mail-triage.interval-minutes=0")
class MailTriageServiceIntegrationTest extends MailTriageTestBase {

    @Autowired
    private TodoService todos;
    @Autowired
    private TodoRepository todoRepository;
    @Autowired
    private ChatConversationRepository conversations;
    @Autowired
    private AgentTokenService agentTokens;
    @Value("${server.servlet.context-path:}")
    private String contextPath;

    // --- the batch

    @Test
    void theAgentGetsNewMailAsOneBatchAndTheMemberSeesItsSummary() throws Exception {
        given(agent.sendMessage(any(), any(), any(), any())).willReturn(completed("Saved the new MOT date."));
        newMail("m1", "m2");

        mailTriage.advanceAll();
        awaitTriage(MailTriage.Status.DONE);

        assertThat(briefsSent()).singleElement().asString()
                .contains("Member: Alex", "[Hestia guide: mail-triage]", "at most 2 reads and 5 searches")
                .contains("\"id\":\"" + mailId("m1") + "\"", "\"subject\":\"About m2\"");
        mockMvc.perform(authenticatedGet("/mail/triages", alex))
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].mailCount").value(2))
                .andExpect(jsonPath("$[0].summary").value("Saved the new MOT date."));
    }

    @Test
    void mailWaitsWhileTheHouseholdHasNoAgent() throws Exception {
        agents.takeFrom(household);
        newMail("m1");

        mailTriage.advanceAll();

        assertThat(mailTriage.triagesOf(alex)).isEmpty();
        verifyNoInteractions(agent);
    }

    @Test
    void theAgentDoesNotRunWithoutNewMail() throws Exception {
        newMail();

        mailTriage.advanceAll();

        verifyNoInteractions(agent);
    }

    @Test
    void aMessageGoesToTheAgentOnceEvenWhenGmailGivesItAgain() throws Exception {
        given(agent.sendMessage(any(), any(), any(), any())).willReturn(completed("Nothing to do."));
        newMail("m1");
        mailTriage.advanceAll();
        awaitTriage(MailTriage.Status.DONE);

        newMail("m1");
        mailTriage.advanceAll();

        assertThat(mailTriage.triagesOf(alex)).hasSize(1);
    }

    @Test
    void theTriageWaitsWhileAMemberWaitsForAChatReply() throws Exception {
        memberWaitsForAReply();
        newMail("m1");

        mailTriage.advanceAll();

        verifyNoInteractions(agent);
        assertThat(mailTriage.triagesOf(alex)).isEmpty();
    }

    @Test
    void oneEmailCanMakeATodoForEachDayButNotTheSameTodoTwice() {
        LocalDate friday = LocalDate.of(2027, 1, 8);
        var form = todos.addFromAgent(household.getUuid(), schoolLetterTodo("Return the trip form", friday));
        var trip = todos.addFromAgent(household.getUuid(), schoolLetterTodo("Pack lunch for the trip", friday.plusDays(7)));
        var formAgain = todos.addFromAgent(household.getUuid(), schoolLetterTodo("Send back the form for the trip", friday));

        assertThat(trip.id()).isNotEqualTo(form.id());
        assertThat(formAgain.id()).isEqualTo(form.id());
    }

    private AgentTodoInput schoolLetterTodo(String title, LocalDate dueOn) {
        return new AgentTodoInput(title, null, TodoKind.OTHER, dueOn, null, null, null, null, null, null, mailId("letter"), null);
    }

    // --- faults

    @Test
    void anUnreachableAgentLosesNoMail() throws Exception {
        given(agent.sendMessage(any(), any(), any(), any()))
                .willThrow(new AgentUnavailableException("connection refused"))
                .willReturn(completed("Nothing to do."));
        newMail("m1");
        mailTriage.advanceAll();
        awaitTriage(MailTriage.Status.RETRY);

        mailTriage.advanceAll();
        awaitTriage(MailTriage.Status.DONE);

        assertThat(messageIdsSent()).as("the same id, so the agent never works twice").hasSize(2).containsOnly(messageIdsSent().getFirst());
    }

    @Test
    void aBatchThatTheAgentFailsThreeTimesEndsSoThatNewerMailGoesOn() throws Exception {
        given(agent.sendMessage(any(), any(), any(), any())).willReturn(new A2aTask("t", "TASK_STATE_FAILED", null));
        newMail("m1");
        for (MailTriage.Status after : List.of(MailTriage.Status.RETRY, MailTriage.Status.RETRY, MailTriage.Status.FAILED)) {
            mailTriage.advanceAll();
            awaitTriage(after);
        }

        assertThat(messageIdsSent()).as("a new try needs a new id").doesNotHaveDuplicates().hasSize(3);
        given(agent.sendMessage(any(), any(), any(), any())).willReturn(completed("Nothing to do."));
        newMail("m2");
        mailTriage.advanceAll();
        awaitTriage(MailTriage.Status.DONE);
    }

    @Test
    void aTriageThatAServerRestartStoppedContinuesWithTheSameAgentTask() throws Exception {
        given(agent.sendMessage(any(), any(), any(), any())).willReturn(completed("Nothing to do."));
        MailTriage stopped = triages.save(new MailTriage(alex, 1, Instant.now()));

        mailTriage.advanceAll();
        awaitTriage(MailTriage.Status.DONE);

        assertThat(messageIdsSent()).containsExactly(stopped.a2aMessageId());
    }

    // --- notifications

    @Test
    void aFineNotifiesTheMemberOnceWithItsTitleAndOpensTheTodo() throws Exception {
        triageAdds(todo("Pay the parking fine", TodoKind.FINE, null));

        mailTriage.advanceAll();
        mailTriage.advanceAll();

        verify(pushSender, times(1)).send(List.of(PHONE), new PushMessage("Pay the parking fine", "From your email",
                Map.of("screen", "todos", "todoId", todoTitled("Pay the parking fine").getId().toString())));
    }

    @Test
    void aTodoFoundAtNightNotifiesInTheMorning() throws Exception {
        given(quietHours.isQuiet(any())).willReturn(true);
        triageAdds(todo("Reply to the school", TodoKind.OTHER, LocalDate.now().plusDays(1)));
        mailTriage.advanceAll();
        verify(pushSender, never()).send(any(), any());

        given(quietHours.isQuiet(any())).willReturn(false);
        mailTriage.advanceAll();

        assertThat(pushes()).containsExactly("Reply to the school: Due tomorrow");
    }

    @Test
    void aPaymentWaitsUntilItsDateIsNear() throws Exception {
        triageAdds(todo("Pay the PayPal minimum", TodoKind.PAYMENT, LocalDate.now().plusDays(24)));
        mailTriage.advanceAll();
        verify(pushSender, never()).send(any(), any());

        Todo payment = todoTitled("Pay the PayPal minimum");
        payment.setDueOn(LocalDate.now().plusDays(3));
        todoRepository.save(payment);
        mailTriage.advanceAll();
        mailTriage.advanceAll();

        String weekday = LocalDate.now().plusDays(3).getDayOfWeek().getDisplayName(TextStyle.FULL, Locale.UK);
        assertThat(pushes()).containsExactly("Pay the PayPal minimum: Due " + weekday);
    }

    @Test
    void aPaymentThatIsDoneBeforeItsDateNotifiesNobody() throws Exception {
        triageAdds(todo("Pay the PayPal minimum", TodoKind.PAYMENT, LocalDate.now().plusDays(24)));
        mailTriage.advanceAll();

        Todo payment = todoTitled("Pay the PayPal minimum");
        payment.setDueOn(LocalDate.now());
        payment.close(Todo.Closed.DONE, "Alex", LocalDate.now());
        todoRepository.save(payment);
        mailTriage.advanceAll();

        verify(pushSender, never()).send(any(), any());
    }

    @Test
    void severalTodosShareOneNotificationWithoutLinks() throws Exception {
        triageAdds(todo("Pay the fine at https://example.com/pay", TodoKind.FINE, LocalDate.now()),
                todo("Reply to the school", TodoKind.OTHER, LocalDate.now().plusDays(1)));

        mailTriage.advanceAll();

        assertThat(pushes()).containsExactly("2 todos from your email: Pay the fine at · Reply to the school");
    }

    @Test
    void onlyNearTodosFromTheMembersOwnEmailNotify() throws Exception {
        LocalDate tomorrow = LocalDate.now().plusDays(1);
        triageAdds(todo("Send a meter reading", TodoKind.METER_READING, LocalDate.now().plusDays(4)),
                new AgentTodoInput("Call the plumber", null, TodoKind.OTHER, tomorrow, null, null, null, null, null, null, null, null),
                new AgentTodoInput("Reply to Sam's club", null, TodoKind.OTHER, tomorrow, null, null, null, null, null, null, "0:m1", null));

        mailTriage.advanceAll();

        verify(pushSender, never()).send(any(), any());
    }

    @Test
    void lostAccessNotifiesTheMemberOnceAndShowsInTheApp() throws Exception {
        given(mailProvider.newSince(any(), any(), any())).willThrow(new MailAccessLostException("the grant has ended", null));
        mailWatch.checkAll();
        mailWatch.checkAll();

        mailTriage.advanceAll();
        mailTriage.advanceAll();

        verify(pushSender, times(1)).send(eq(List.of(PHONE)), eq(new PushMessage("Hestia",
                "Hestia can no longer read your inbox. Connect it again.", Map.of("screen", "household"))));
        mockMvc.perform(authenticatedGet("/mail/watch", alex)).andExpect(jsonPath("$.accessLost").value(true));
    }

    @Test
    void mailThatArrivedWhileAccessWasLostIsFoundAfterTheMemberConnectsAgain() throws Exception {
        given(mailProvider.newSince(any(), any(), any())).willThrow(new MailAccessLostException("the grant has ended", null));
        mailWatch.checkAll();

        mailWatch.accessRestored(alex);

        assertThat(mailWatch.watchOf(alex)).get().satisfies(watch -> {
            assertThat(watch.isAccessLost()).isFalse();
            assertThat(watch.getPosition()).as("the check goes on from here").isEqualTo("100");
        });
    }

    // --- what unattended work may do

    @Test
    void unattendedWorkCannotMakeAnAreaButAMembersChatCan() {
        triages.save(new MailTriage(alex, 1, Instant.now()));
        try (McpTestClient client = new McpTestClient("http://localhost:" + port, contextPath + "/mcp",
                agentTokens.issue(alex, AgentTokenClass.MAIN).secret(), objectMapper)) {
            Map<String, Object> pets = Map.of("key", "pets", "icon", "paw", "name", "Pets", "purpose", "Vet visits");

            assertThat(McpTestClient.textOf(client.callTool("create_area", pets))).startsWith("No member is here to ask for this");
            assertThat(client.callTool("list_todos", Map.of()).isError()).isNotEqualTo(true);

            memberWaitsForAReply();
            assertThat(McpTestClient.textOf(client.callTool("create_area", pets))).doesNotStartWith("No member is here");
        }
    }

    // --- the member's setting

    @Test
    void aMemberTurnsTheWatchOffAndWaitingMailIsForgotten() throws Exception {
        newMail("m1");

        mockMvc.perform(authenticatedPut("/mail/watch", alex).content("{\"on\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.on").value(false));
        mailTriage.advanceAll();

        verifyNoInteractions(agent);
        assertThat(incomingMail.existsByInboxAndMessageId(alex, "m1")).isFalse();
    }

    @Test
    void onlyTheMemberWhoTurnedItOnIsWatchedAndTheWatchNeedsAConnectedInbox() throws Exception {
        var sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", household);

        mockMvc.perform(authenticatedGet("/mail/watch", sam)).andExpect(jsonPath("$.on").value(false));
        mockMvc.perform(authenticatedPut("/mail/watch", sam).content("{\"on\": true}")).andExpect(status().isConflict());
        mockMvc.perform(authenticatedGet("/mail/triages", sam)).andExpect(jsonPath("$", hasSize(0)));
    }

    /** A triage of one new message runs to its end, and the agent adds these todos in it. */
    private void triageAdds(AgentTodoInput... added) throws Exception {
        given(agent.sendMessage(any(), any(), any(), any())).willAnswer(call -> {
            List.of(added).forEach(todo -> todos.addFromAgent(household.getUuid(), todo));
            return completed("Added a todo.");
        });
        newMail("m1");
        mailTriage.advanceAll();
        awaitTriage(MailTriage.Status.DONE);
    }

    private AgentTodoInput todo(String title, TodoKind kind, LocalDate dueOn) {
        return new AgentTodoInput(title, null, kind, dueOn, null, null, null, null, null, null, mailId("m1"), null);
    }

    private Todo todoTitled(String title) {
        return todoRepository.findAllByHousehold(household).stream()
                .filter(todo -> todo.getTitle().equals(title)).findFirst().orElseThrow();
    }

    /** Each notification as "title: body". */
    private List<String> pushes() {
        return mockingDetails(pushSender).getInvocations().stream()
                .map(call -> call.<PushMessage>getArgument(1))
                .map(push -> push.title() + ": " + push.body())
                .toList();
    }

    private void memberWaitsForAReply() {
        ChatConversation chat = new ChatConversation(alex, null);
        chat.addMemberMessage("Hello");
        chat.addPendingAgentReply();
        conversations.save(chat);
    }

    private List<String> messageIdsSent() {
        return sent(2);
    }

    private List<String> briefsSent() {
        return sent(3);
    }

    private List<String> sent(int argument) {
        return mockingDetails(agent).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals("sendMessage"))
                .map(call -> call.<String>getArgument(argument))
                .toList();
    }
}
