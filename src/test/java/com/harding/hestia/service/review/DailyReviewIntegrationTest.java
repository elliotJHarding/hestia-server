package com.harding.hestia.service.review;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.dto.area.AreaDtos.AgentTodoInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.agent.UnattendedRun.Status;
import com.harding.hestia.entity.area.TodoKind;
import com.harding.hestia.entity.mail.MailTriage;
import com.harding.hestia.entity.push.PushDevice;
import com.harding.hestia.entity.review.DailyReview;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.entity.user.token.GoogleOauthToken;
import com.harding.hestia.mcp.McpTestClient;
import com.harding.hestia.repository.*;
import com.harding.hestia.service.agent.A2aClient;
import com.harding.hestia.service.agent.A2aTask;
import com.harding.hestia.service.agent.AgentTokenService;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.FollowUpService;
import com.harding.hestia.service.area.TodoService;
import com.harding.hestia.service.calendar.CalendarGateway;
import com.harding.hestia.service.calendar.CalendarGateway.CalendarInfo;
import com.harding.hestia.service.calendar.CalendarGateway.EventDetails;
import com.harding.hestia.service.calendar.EventTime;
import com.harding.hestia.service.calendar.InMemoryCalendars;
import com.harding.hestia.service.push.PushMessage;
import com.harding.hestia.service.push.PushSender;
import com.harding.hestia.util.TestAgents;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.awaitility.Awaitility.await;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * A morning in the household of Alex and Sam. The agent is a mock that calls the real MCP tools. Not transactional:
 * the review runs on another thread.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class DailyReviewIntegrationTest extends BaseControllerTest {

    private static final LocalDate TODAY = LocalDate.now(EventTime.ZONE);
    private static final Instant MORNING = TODAY.atTime(7, 5).atZone(EventTime.ZONE).toInstant();

    @DynamicPropertySource
    static void reviewsAreOnAndTodayHasNoWeekAhead(DynamicPropertyRegistry properties) {
        properties.add("hestia.daily-review.enabled", () -> true);
        properties.add("hestia.daily-review.week-ahead-day", () -> TODAY.plusDays(3).getDayOfWeek());
    }

    @TestBean
    private CalendarGateway calendarGateway;

    static CalendarGateway calendarGateway() {
        return new InMemoryCalendars();
    }

    @MockitoBean
    private A2aClient agent;
    @MockitoBean
    private PushSender pushSender;

    @Autowired
    private TestAgents agents;
    @Autowired
    private DailyReviewService dailyReviews;
    @Autowired
    private AgendaService agendas;
    @Autowired
    private DailyReviewRepository reviews;
    @Autowired
    private FollowUpRepository followUps;
    @Autowired
    private QuestionRepository questions;
    @Autowired
    private MailTriageRepository triages;
    @Autowired
    private TodoRepository todoRepository;
    @Autowired
    private TodoService todos;
    @Autowired
    private PushDeviceRepository devices;
    @Autowired
    private AccessTokenRepository grants;
    @Autowired
    private AgentTokenService agentTokenService;
    @Autowired
    private AgentTokenRepository agentTokens;
    @Value("${server.servlet.context-path:}")
    private String contextPath;

    private InMemoryCalendars google;
    private FamilyGroup household;
    private AppUser alex;
    private AppUser sam;
    private McpTestClient tools;

    @BeforeEach
    void aHouseholdWithAnAgent() {
        super.baseSetUp();
        google = (InMemoryCalendars) calendarGateway;
        household = createTestFamilyGroup("Harding");
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", household);
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", household);
        devices.save(new PushDevice("alex-phone", alex));
        devices.save(new PushDevice("sam-phone", sam));
        given(pushSender.send(any(), any())).willReturn(Set.of());
        tools = new McpTestClient("http://localhost:" + port, contextPath + "/mcp",
                agentTokenService.issue(alex, AgentTokenClass.MAIN).secret(), objectMapper);
    }

    @AfterEach
    void removeHousehold() {
        tools.close();
        google.clear();
        reviews.deleteAll(reviews.findAllByHousehold(household));
        followUps.deleteAll(followUps.findAllByHouseholdOrderByLookOn(household));
        questions.deleteAll(questions.findAllByHouseholdOrderByAskedAt(household));
        todoRepository.deleteAll(todoRepository.findAllByHousehold(household));
        List.of(alex, sam).forEach(member -> triages.deleteAll(triages.findTop50ByMemberOrderByStartedAtDesc(member)));
        devices.deleteAllByTokenIn(List.of("alex-phone", "sam-phone"));
        agentTokens.deleteAll(agentTokens.findAllByHouseholdOrderByCreatedAt(household));
        grants.deleteById(alex.getEmail());
        appUserRepository.deleteAll(List.of(alex, sam));
        familyGroupRepository.delete(household);
    }

    // --- the morning

    @Test
    void theAgentGetsTheAgendaAndEachMemberGetsTheirOwnLinesOfTheBrief() throws Exception {
        alexsCalendarHas("Anniversary dinner", 1);
        UUID todo = aTodo("Pay the parking fine", TODAY.plusDays(1));
        duringTheReview(() -> tools.call("save_brief", Map.of("lines", List.of(
                Map.of("subject", "Parking fine", "detail", "It doubles after tomorrow", "todoId", todo.toString(), "date", TODAY.toString()),
                Map.of("subject", "Anniversary dinner", "member", "Alex", "area", "calendar", "date", TODAY.toString())))));

        morningPasses();

        assertThat(taskSent()).contains("[Hestia guide: daily-review]", "\"title\":\"Anniversary dinner\"", "\"seenBy\":[\"Alex\"]",
                "\"title\":\"Pay the parking fine\"", "\"mention\":\"TOMORROW\"");
        mockMvc.perform(authenticatedGet("/brief", alex)).andExpect(jsonPath("$.lines", hasSize(2)))
                .andExpect(jsonPath("$.lines[0].subject").value("Parking fine"))
                .andExpect(jsonPath("$.lines[0].detail").value("It doubles after tomorrow"))
                .andExpect(jsonPath("$.lines[0].date").value(TODAY.toString()))
                .andExpect(jsonPath("$.lines[0].todoId").value(todo.toString()))
                .andExpect(jsonPath("$.lines[1].onlyYou").value(true));
        mockMvc.perform(authenticatedGet("/brief", sam)).andExpect(jsonPath("$.lines", hasSize(1)));
        verify(pushSender).send(List.of("alex-phone"), brief("Hestia has 2 things for you today"));
        verify(pushSender).send(List.of("sam-phone"), brief("Hestia has 1 thing for you today"));

        mockMvc.perform(authenticatedPost("/brief/close", alex)).andExpect(status().isNoContent());
        mockMvc.perform(authenticatedGet("/brief", alex)).andExpect(jsonPath("$.lines", hasSize(0)));
        mockMvc.perform(authenticatedGet("/brief", sam)).andExpect(jsonPath("$.lines", hasSize(1)));
    }

    @Test
    void aLineAboutAnotherDayWaitsOnHomeWithoutANotification() throws Exception {
        UUID todo = aTodo("Pay the parking fine", TODAY.plusDays(1));
        duringTheReview(() -> tools.call("save_brief", Map.of("lines", List.of(
                Map.of("subject", "Parking fine", "todoId", todo.toString()),
                Map.of("subject", "Car insurance unclear", "area", "cars")))));

        morningPasses();

        mockMvc.perform(authenticatedGet("/brief", alex)).andExpect(jsonPath("$.lines", hasSize(2)))
                .andExpect(jsonPath("$.lines[0].date").value(TODAY.plusDays(1).toString()))
                .andExpect(jsonPath("$.lines[1].date").isEmpty());
        verify(pushSender, never()).send(any(), any());
    }

    @Test
    void aBriefWithNoLinesSendsNoNotification() {
        aTodo("Pay the parking fine", TODAY.plusDays(1));
        duringTheReview(() -> { });

        morningPasses();

        verify(pushSender, never()).send(any(), any());
    }

    @Test
    void aMorningWithNothingToLookAtStartsNoAgentRunAndIsLookedAtOnce() {
        dailyReviews.advanceAll(MORNING);
        aTodo("Pay the parking fine", TODAY.plusDays(1));
        dailyReviews.advanceAll(MORNING.plusSeconds(60));

        verifyNoInteractions(agent);
        assertThat(today().getStatus()).isEqualTo(Status.SKIPPED);
    }

    @Test
    void theReviewWaitsForTheMorningAndForARunningTriage() {
        aTodo("Pay the parking fine", TODAY.plusDays(1));

        dailyReviews.advanceAll(MORNING.minus(Duration.ofMinutes(10)));
        dailyReviews.advanceAll(MORNING.plus(Duration.ofHours(6)));
        triages.save(new MailTriage(alex, 1, Instant.now()));
        dailyReviews.advanceAll(MORNING);

        verifyNoInteractions(agent);
        assertThat(reviews.findAllByHousehold(household)).isEmpty();
    }

    @Test
    void theBriefNamesTheNightsTodosFromTheMembersEmail() {
        MailTriage night = new MailTriage(alex, 1, Instant.now().minusSeconds(60));
        night.done("Added a todo.", Instant.now());
        triages.save(night);
        todos.addFromAgent(household.getUuid(), new AgentTodoInput("Pay the parking fine", null, TodoKind.FINE, TODAY.plusDays(1),
                null, null, null, null, null, alex.getId() + ":m1", null));
        duringTheReview(() -> tools.call("save_brief", Map.of("lines", List.of(Map.of("subject", "Parking fine", "date", TODAY.toString())))));
        assertThat(dailyReviews.isBriefComing(household, MORNING)).isTrue();

        morningPasses();

        verify(pushSender).send(List.of("alex-phone"), brief("Hestia has 1 thing for you today. From your email: Pay the parking fine"));
        assertThat(triages.findAllByMemberAndNotificationDueTrue(alex)).isEmpty();
        assertThat(dailyReviews.isBriefComing(household, MORNING)).isFalse();
    }

    // --- what a review may do

    @Test
    void aReviewAsksOneQuestionAndMakesNoArea() {
        reviews.save(new DailyReview(household, TODAY, "{}", Instant.now().minusSeconds(1)));

        assertThat(tools.callTool("ask_member", question("insurance.fiat")).isError()).isNotEqualTo(true);
        assertThat(refusal("ask_member", question("insurance.travel"))).startsWith("A review asks one question at most");
        assertThat(refusal("create_area", Map.of("key", "pets", "icon", "paw", "name", "Pets", "purpose", "Vet visits")))
                .startsWith("No member is here to ask for this");
    }

    @Test
    void aTriagePreparesNoTodoBecauseAnEmailStartsIt() {
        UUID todo = aTodo("Compare renewal prices", TODAY.plusDays(20));
        Map<String, Object> prepared = Map.of("id", todo.toString(), "prepared", "Old price £287.18, new price £326.02 (email, 20 Dec).");
        assertThat(tools.call("prepare_todo", prepared).get("prepared").asText()).startsWith("Old price");
        assertThat(refusal("prepare_todo", Map.of("id", todo.toString(), "prepared", "Pay at https://example.com")))
                .isEqualTo("The prepared text cannot hold a link.");

        triages.save(new MailTriage(alex, 1, Instant.now()));

        assertThat(refusal("prepare_todo", prepared)).startsWith("No member is here to ask for this");
    }

    @Test
    void onlyARunningReviewWritesABriefAndOnlyAShortOne() {
        Map<String, Object> line = Map.of("subject", "Parking fine");
        assertThat(refusal("save_brief", Map.of("lines", List.of(line)))).startsWith("Only a daily review writes the brief");

        reviews.save(new DailyReview(household, TODAY, "{}", Instant.now()));

        assertThat(refusal("save_brief", Map.of("lines", List.of(line, line, line, line)))).contains("The limit is 3");
        assertThat(refusal("save_brief", Map.of("lines", List.of(Map.of("subject", "x".repeat(41))))))
                .isEqualTo("subject has 41 characters. The limit is 40.");
        assertThat(refusal("save_brief", Map.of("lines", List.of(Map.of("subject", "Parking fine", "detail", "x".repeat(61))))))
                .isEqualTo("detail has 61 characters. The limit is 60.");
    }

    // --- patterns

    @Test
    void onceAWeekTheReviewSeesWhatTheMembersTurnedDownWhenItShowsAPattern() {
        LocalDate weekAhead = TODAY.plusDays(3);
        turnDown("Read the school newsletter");
        turnDown("Read the club newsletter");
        assertThat(agendas.agendaOf(household, weekAhead, Optional.empty()).turnedDown()).as("two are no pattern").isEmpty();

        turnDown("Read the council newsletter");

        assertThat(agendas.agendaOf(household, weekAhead, Optional.empty()).turnedDown())
                .extracting(Agenda.TurnedDown::title, Agenda.TurnedDown::by)
                .contains(tuple("Read the council newsletter", "Sam")).hasSize(3);
        assertThat(agendas.agendaOf(household, TODAY, Optional.empty()).turnedDown()).as("not each day").isEmpty();
    }

    // --- follow-ups

    @Test
    void theThirdLookWithNoResultGoesToAMember() {
        String id = aFollowUp().get("id").asText();
        assertThat(aFollowUp().get("id").asText()).as("one topic has one open follow-up").isEqualTo(id);
        Map<String, Object> look = Map.of("id", id, "basis", "No email from an insurer.", "lookOn", TODAY.plusDays(3).toString());

        tools.call("save_follow_up", look);
        assertThat(tools.call("save_follow_up", look).get("looks").asInt()).isEqualTo(2);

        assertThat(refusal("save_follow_up", look)).startsWith("You looked 3 times with no result. Give it to a member now");
        tools.call("close_follow_up", Map.of("id", id, "result", "Asked the members."));
        assertThat(tools.call("list_follow_ups", Map.of()).get(0).get("status").asText()).isEqualTo("CLOSED");
    }

    @Test
    void aMemberAnswersAFollowUpAndTheNextReviewGetsTheAnswer() throws Exception {
        String id = aFollowUp().get("id").asText();
        duringTheReview(() -> { });

        mockMvc.perform(authenticatedPost("/follow-ups/" + id + "/answer", sam).content("{\"answer\": \"Yes, with Admiral\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.closedBy").value("Sam"));
        mockMvc.perform(authenticatedPost("/follow-ups/" + id + "/end", alex)).andExpect(status().isNotFound());
        morningPasses();

        assertThat(taskSent()).contains("\"result\":\"Yes, with Admiral\"", "\"status\":\"ANSWERED\"");
    }

    @Test
    void aYearlyReminderReachesItsMemberAndComesBackNextYear() throws Exception {
        String id = aReminderForSam("cars.fiat-insurance", TODAY).get("id").asText();
        LocalDate nextYear = TODAY.plusYears(1);
        duringTheReview(() -> {
            tools.call("save_brief", Map.of("lines", List.of(Map.of("subject", "Pay your mum", "member", "Sam", "date", TODAY.toString()))));
            tools.call("close_follow_up", Map.of("id", id, "result", "Reminded Sam.", "nextLookOn", nextYear.toString()));
        });

        morningPasses();

        assertThat(taskSent()).contains("\"member\":\"Sam\"");
        verify(pushSender).send(List.of("sam-phone"), brief("Hestia has 1 thing for you today"));
        verify(pushSender, never()).send(eq(List.of("alex-phone")), any());
        mockMvc.perform(authenticatedGet("/follow-ups", sam))
                .andExpect(jsonPath("$[0].status").value("OPEN"))
                .andExpect(jsonPath("$[0].lookOn").value(nextYear.toString()))
                .andExpect(jsonPath("$[1].status").value("CLOSED"));
    }

    @Test
    void aReminderForOneMemberDoesNotExistForTheOthers() throws Exception {
        String id = aReminderForSam("gifts.alex-birthday", TODAY.plusDays(9)).get("id").asText();

        mockMvc.perform(authenticatedGet("/follow-ups", alex)).andExpect(jsonPath("$", hasSize(0)));
        mockMvc.perform(authenticatedPost("/follow-ups/" + id + "/end", alex)).andExpect(status().isNotFound());
        mockMvc.perform(authenticatedPost("/follow-ups/" + id + "/end", sam)).andExpect(status().isOk());
    }

    @Test
    void remindersForALaterSeasonLeaveRoomForTheProblemsOfNow() {
        for (int i = 0; i < FollowUpService.MAX_OPEN; i++) {
            aReminderForSam("yearly.payment-" + i, TODAY.plusMonths(10));
        }
        for (int i = 0; i < FollowUpService.MAX_OPEN; i++) {
            aReminderForSam("near.payment-" + i, TODAY.plusDays(5));
        }

        assertThat(refusal("save_follow_up", reminderForSam("near.one-more", TODAY.plusDays(5)))).startsWith("10 follow-ups are open");
        assertThat(aReminderForSam("yearly.one-more", TODAY.plusMonths(10)).get("status").asText()).isEqualTo("OPEN");
    }

    @Test
    void aHouseholdWhoseAgentIsGoneGetsNoReview() {
        aTodo("Pay the parking fine", TODAY.plusDays(1));
        agents.takeFrom(household);

        dailyReviews.advanceAll(MORNING);

        verifyNoInteractions(agent);
        assertThat(reviews.findAllByHousehold(household)).isEmpty();
    }

    // --- helpers

    private void duringTheReview(Runnable work) {
        given(agent.sendMessage(any(), any(), any(), any())).willAnswer(call -> {
            work.run();
            return new A2aTask(UUID.randomUUID().toString(), "TASK_STATE_COMPLETED", "Prepared one todo.");
        });
    }

    /** The review runs, and the next minute tells the members. */
    private void morningPasses() {
        dailyReviews.advanceAll(MORNING);
        await().atMost(Duration.ofSeconds(10)).until(() -> today().getStatus() == Status.DONE);
        dailyReviews.advanceAll(MORNING.plusSeconds(60));
    }

    private DailyReview today() {
        return reviews.findByHousehold_UuidAndDay(household.getUuid(), TODAY).orElseThrow();
    }

    private String taskSent() {
        return mockingDetails(agent).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals("sendMessage"))
                .map(call -> call.<String>getArgument(3)).findFirst().orElseThrow();
    }

    private void alexsCalendarHas(String title, int inDays) {
        GoogleOauthToken grant = new GoogleOauthToken();
        grant.setId(alex.getEmail());
        grants.save(grant);
        google.share(alex, new CalendarInfo(alex.getEmail(), "Alex", null, true, true, new CalendarGateway.Look(null, true)));
        var start = TODAY.plusDays(inDays).atTime(19, 0);
        google.put(alex.getEmail(), new EventDetails(title, new EventTime(false, start, start.plusHours(2)), null, null), false);
    }

    private UUID aTodo(String title, LocalDate dueOn) {
        return todos.addFromAgent(household.getUuid(),
                new AgentTodoInput(title, null, TodoKind.OTHER, dueOn, null, null, null, null, null, null, null)).id();
    }

    private void turnDown(String title) {
        UUID fromAnEmail = todos.addFromAgent(household.getUuid(), new AgentTodoInput(title, null, TodoKind.OTHER, null, null,
                null, null, null, null, "email of " + title, "Newsletter email")).id();
        todos.remove(household.getUuid(), fromAnEmail, Actor.member(sam));
    }

    private JsonNode aFollowUp() {
        return tools.call("save_follow_up", Map.of("topic", "insurance.fiat-cover", "question", "Is the Fiat insured?",
                "basis", "The old policy ended.", "lookOn", TODAY.toString()));
    }

    private JsonNode aReminderForSam(String topic, LocalDate lookOn) {
        return tools.call("save_follow_up", reminderForSam(topic, lookOn));
    }

    private static Map<String, Object> reminderForSam(String topic, LocalDate lookOn) {
        return Map.of("member", "Sam", "topic", topic, "question", "Remind Sam to pay",
                "basis", "Sam asked in a chat for a reminder each year.", "lookOn", lookOn.toString());
    }

    private static Map<String, Object> question(String topic) {
        return Map.of("topic", topic, "text", "Is it insured?", "evidence", "Based on your email", "finding", "The old policy ended",
                "facts", List.of("1 Dec: policy ended"), "guess", "I assume that it is insured.",
                "answers", List.of(Map.of("answer", "Yes", "then", "I will look for the policy."), Map.of("answer", "No", "then", "I will add a todo.")));
    }

    private String refusal(String tool, Map<String, Object> arguments) {
        var result = tools.callTool(tool, arguments);
        assertThat(result.isError()).isTrue();
        return McpTestClient.textOf(result);
    }

    private static PushMessage brief(String body) {
        return new PushMessage("Hestia", body, Map.of("screen", "home"));
    }
}
