package com.harding.hestia.mcp;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.mail.MailTriage;
import com.harding.hestia.entity.user.ActiveCalendar;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.entity.user.token.GoogleOauthToken;
import com.harding.hestia.repository.*;
import com.harding.hestia.service.agent.AgentTokenService;
import com.harding.hestia.service.calendar.CalendarGateway;
import com.harding.hestia.service.calendar.CalendarGateway.CalendarInfo;
import com.harding.hestia.service.calendar.CalendarGateway.EventDetails;
import com.harding.hestia.service.calendar.EventTime;
import com.harding.hestia.service.calendar.HouseholdCalendars;
import com.harding.hestia.service.calendar.InMemoryCalendars;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.test.context.bean.override.convention.TestBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Alex and Sam share a Family calendar, and only Alex lets Hestia manage events. The agent calls the tools through a
 * real MCP client, and the members approve in the app. Not transactional: the MCP servlet works on its own thread.
 */
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class McpCalendarToolsIntegrationTest extends BaseControllerTest {

    private static final LocalDate DAY = LocalDate.now(EventTime.ZONE).plusDays(3);

    @TestBean
    private CalendarGateway calendarGateway;

    static CalendarGateway calendarGateway() {
        return new InMemoryCalendars();
    }

    @Autowired
    private HouseholdCalendars householdCalendars;
    @Autowired
    private AccessTokenRepository grants;
    @Autowired
    private ActiveCalendarRepository activeCalendars;
    @Autowired
    private CalendarConnectionRepository connections;
    @Autowired
    private CalendarNoteRepository notes;
    @Autowired
    private HestiaEventRepository hestiaEvents;
    @Autowired
    private CalendarProposalRepository proposals;
    @Autowired
    private MailTriageRepository triages;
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
    private String family;
    private String alexs;
    private McpTestClient agent;

    @BeforeEach
    void shareAFamilyCalendar() {
        super.baseSetUp();
        google = (InMemoryCalendars) calendarGateway;
        household = createTestFamilyGroup("Harding");
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", household);
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", household);
        family = "family-" + household.getUuid();
        alexs = alex.getEmail();
        google.share(alex, new CalendarInfo(alexs, "Alex", null, true, true, new CalendarGateway.Look(null, true)));
        google.share(alex, new CalendarInfo(family, "Family", null, true, true, new CalendarGateway.Look(null, true)));
        google.share(sam, new CalendarInfo(family, "Our family", null, true, false, new CalendarGateway.Look(null, true)));
        List.of(alex, sam).forEach(this::linkGoogle);
        householdCalendars.connected(alex);
        agent = new McpTestClient("http://localhost:" + port, contextPath + "/mcp",
                agentTokenService.issue(alex, AgentTokenClass.MAIN).secret(), objectMapper);
    }

    @AfterEach
    void removeHousehold() {
        agent.close();
        google.clear();
        proposals.deleteAll(proposals.findAll());
        hestiaEvents.deleteAll(hestiaEvents.findAllByHousehold_Uuid(household.getUuid()));
        notes.deleteAll(notes.findAllByHousehold_Uuid(household.getUuid()));
        triages.deleteAll(triages.findTop50ByMemberOrderByStartedAtDesc(alex));
        connections.deleteByMember(alex);
        for (AppUser member : List.of(alex, sam)) {
            activeCalendars.deleteAll(activeCalendars.findByUser(member));
            grants.deleteById(member.getEmail());
        }
        agentTokens.deleteAll(agentTokens.findAllByHouseholdOrderByCreatedAt(household));
        appUserRepository.deleteAll(List.of(alex, sam));
        familyGroupRepository.delete(household);
    }

    // --- what each calendar is for

    @Test
    void aSharedCalendarShowsOnceWithItsOwnersName() {
        JsonNode calendars = agent.call("list_calendars", Map.of()).get("calendars");

        assertThat(calendars.findValuesAsText("name")).containsExactly("Alex", "Family");
        assertThat(calendars.at("/1/owners/0").asText()).isEqualTo("Alex");
        assertThat(calendars.at("/1/purpose").isNull()).isTrue();
    }

    @Test
    void whatAMemberSaidIsNotReplacedByWhatTheAgentInfers() {
        note(family, "EVENTS", true);

        assertThat(errorOf("save_calendar_note", Map.of("calendarId", family, "purpose", "Work", "use", "READ_ONLY")))
                .contains("Their word wins");
    }

    @Test
    void theAgentCannotUndoWhatAMemberDecidedInTheApp() throws Exception {
        note(family, "EVENTS", false);

        decideCalendar(sam, family, "School only", "READ_ONLY").andExpect(status().isNoContent());

        assertThat(errorOf("save_calendar_note", Map.of("calendarId", family, "purpose", "Everything", "use", "EVENTS")))
                .contains("School only").contains("Their word wins");
    }

    @Test
    void whenAMemberChoosesOnlyTheUseTheAgentAddsThePurpose() throws Exception {
        decideCalendar(alex, family, null, "READ_ONLY").andExpect(status().isNoContent());
        assertThat(agent.call("list_calendars", Map.of()).at("/calendars/1/purpose").isNull()).isTrue();

        note(family, "EVENTS", false);

        JsonNode calendar = agent.call("list_calendars", Map.of()).at("/calendars/1");
        assertThat(calendar.get("purpose").asText()).isEqualTo("A purpose");
        assertThat(calendar.get("use").asText()).isEqualTo("READ_ONLY");
    }

    @Test
    void aMemberCannotDecideAboutACalendarThatTheyDoNotSee() throws Exception {
        decideCalendar(sam, alexs, "Mine now", "IGNORED").andExpect(status().isNotFound());

        assertThat(notes.findAllByHousehold_Uuid(household.getUuid())).isEmpty();
    }

    @Test
    void noEmailCanChangeWhatACalendarIsFor() {
        triages.save(new MailTriage(alex, 1, Instant.now()));

        assertThat(errorOf("save_calendar_note", Map.of("calendarId", family, "purpose", "Work", "use", "IGNORED", "saidByMember", true)))
                .contains("No member is here");
    }

    @Test
    void beforeTheFirstLookOnlyTheCalendarsThatAMemberChoseAreRead() {
        activeCalendars.save(new ActiveCalendar().user(sam).calendarId(family));
        google.put(family, at("Parents evening", 18), false);
        google.put(alexs, at("Alex's appointment", 9), false);

        assertThat(eventsThatDay().findValuesAsText("title")).containsExactly("Parents evening");
    }

    @Test
    void anIgnoredCalendarIsNoLongerRead() {
        activeCalendars.save(new ActiveCalendar().user(alex).calendarId(alexs));
        note(family, "EVENTS", false);
        note(alexs, "IGNORED", true);
        google.put(alexs, at("Alex's appointment", 9), false);

        assertThat(eventsThatDay()).isEmpty();
        assertThat(errorOf("get_calendar_events", Map.of("calendarId", alexs))).contains("asked Hestia not to read Alex");
        assertThat(activeCalendars.findByUser(alex)).isEmpty();
    }

    @Test
    void anEventInTwoCalendarsShowsOnceWithTheMembersOfBoth() {
        note(family, "EVENTS", false);
        note(alexs, "EVENTS", false);
        google.put(alexs, at("Parents evening", 18), false);
        google.put(family, at("Parents evening", 18), false);

        JsonNode events = eventsThatDay();

        assertThat(events).hasSize(1);
        assertThat(events.at("/0/members")).extracting(JsonNode::asText).containsExactly("Alex", "Sam");
    }

    // --- adding

    @Test
    void anEventIsAddedWithNoApprovalAndNamesItsClashes() {
        note(family, "EVENTS", false);
        note(alexs, "EVENTS", false);
        google.put(alexs, at("Dentist", 15), false);

        JsonNode added = agent.call("add_calendar_event", Map.of("calendarId", family, "title", "Boiler service", "start", DAY + "T15:30"));

        assertThat(added.get("calendar").asText()).isEqualTo("Family");
        assertThat(added.at("/clashes/0").asText()).isEqualTo("Dentist (Alex, 15:00)");
        assertThat(google.find(added.get("id").asText()).orElseThrow().time())
                .isEqualTo(EventTime.hours(DAY.atTime(15, 30), DAY.atTime(16, 30)));
    }

    @Test
    void theSameEventIsNotAddedTwice() {
        note(family, "EVENTS", false);
        String existing = google.put(family, at("Parents evening", 18), false);

        JsonNode added = agent.call("add_calendar_event", Map.of("calendarId", family, "title", "parents evening",
                "start", DAY + "T18:00"));

        assertThat(added.get("alreadyThere").asBoolean()).isTrue();
        assertThat(added.get("id").asText()).isEqualTo(existing);
        assertThat(google.titlesIn(family)).hasSize(1);
    }

    @Test
    void anEventThatAMemberRemovedDoesNotComeBackFromTheSameEmail() {
        note(family, "EVENTS", false);
        Map<String, Object> visit = Map.of("calendarId", family, "title", "Engineer", "start", DAY.toString(), "sourceEmailId", "1:abc");
        String id = agent.call("add_calendar_event", visit).get("id").asText();
        agent.call("cancel_calendar_event", Map.of("id", id, "reason", "Alex removed it"));

        assertThat(errorOf("add_calendar_event", visit)).contains("already added an event");
    }

    @Test
    void eventsGoOnlyToACalendarThatIsKnownAndForEvents() {
        Map<String, Object> event = Map.of("calendarId", family, "title", "Trip", "start", DAY.toString());

        assertThat(errorOf("add_calendar_event", event)).contains("Nobody worked out yet");
        note(family, "READ_ONLY", false);
        assertThat(errorOf("add_calendar_event", event)).contains("does not change events in Family");
    }

    @Test
    void eventsNeedAMemberWhoLetsHestiaManageThem() {
        note(family, "EVENTS", false);
        connections.deleteByMember(alex);

        assertThat(errorOf("add_calendar_event", Map.of("calendarId", family, "title", "Trip", "start", DAY.toString())))
                .contains("can connect the calendar in Household");
    }

    // --- changing

    @Test
    void theAgentsOwnEventMovesToTheRightCalendarAtOnceAndStaysItsOwn() {
        note(family, "EVENTS", false);
        note(alexs, "EVENTS", false);
        String id = addSwimming(alexs);

        JsonNode moved = change(id, Map.of("toCalendarId", family));

        assertThat(moved.get("outcome").asText()).isEqualTo("DONE");
        assertThat(google.titlesIn(alexs)).isEmpty();
        String inFamily = eventsThatDay().at("/0/id").asText();
        assertThat(change(inFamily, Map.of("start", DAY + "T17:00")).get("outcome").asText()).isEqualTo("DONE");
        assertThat(google.find(inFamily).orElseThrow().time()).isEqualTo(EventTime.hours(DAY.atTime(17, 0), DAY.atTime(18, 0)));
    }

    @Test
    void aMembersEventChangesOnlyAfterAMemberApproves() throws Exception {
        note(family, "EVENTS", false);
        String id = google.put(family, at("Dentist", 15), false);

        assertThat(change(id, Map.of("start", DAY + "T16:00")).get("outcome").asText()).isEqualTo("WAITS_FOR_APPROVAL");

        assertThat(google.find(id)).contains(at("Dentist", 15));
        decide(sam, "approve").andExpect(status().isNoContent());
        assertThat(google.find(id)).contains(at("Dentist", 16));
        assertThat(waitingProposals(sam)).isEmpty();
    }

    @Test
    void anEventOfTheAgentThatAMemberEditedIsTheMembers() throws Exception {
        note(family, "EVENTS", false);
        String id = addSwimming(family);
        google.edit(id, at("Swimming with Jo", 17));

        JsonNode cancelled = agent.call("cancel_calendar_event", Map.of("id", id, "reason", "The pool is closed"));

        assertThat(cancelled.get("outcome").asText()).isEqualTo("WAITS_FOR_APPROVAL");
        decide(alex, "decline").andExpect(status().isNoContent());
        assertThat(google.find(id)).contains(at("Swimming with Jo", 17));
    }

    @Test
    void anApprovalOfAnEventThatChangedSinceDoesNothing() throws Exception {
        note(family, "EVENTS", false);
        String id = google.put(family, at("Dentist", 15), false);
        agent.call("cancel_calendar_event", Map.of("id", id, "reason", "The dentist cancelled"));
        google.edit(id, at("Dentist", 11));

        decide(alex, "approve").andExpect(status().isConflict());

        assertThat(google.find(id)).contains(at("Dentist", 11));
        assertThat(waitingProposals(alex)).isEmpty();
    }

    @Test
    void anotherHouseholdCannotSeeOrDecideAProposal() throws Exception {
        note(family, "EVENTS", false);
        String id = google.put(family, at("Dentist", 15), false);
        agent.call("cancel_calendar_event", Map.of("id", id, "reason", "The dentist cancelled"));
        FamilyGroup others = createTestFamilyGroup("Others");
        AppUser stranger = createTestUserWithFamily(uniqueEmail("stranger"), "Stranger", others);
        String proposal = waitingProposals(alex).at("/0/id").asText();

        assertThat(waitingProposals(stranger)).isEmpty();
        mockMvc.perform(authenticatedPost("/calendar/proposals/" + proposal + "/approve", stranger)).andExpect(status().isNotFound());
        assertThat(google.find(id)).isPresent();
        appUserRepository.delete(stranger);
        familyGroupRepository.delete(others);
    }

    @Test
    void anEventWithGuestsNeverChanges() {
        note(family, "EVENTS", false);
        String id = google.put(family, at("Dinner with the Smiths", 19), true);

        assertThat(errorOf("change_calendar_event", Map.of("id", id, "title", "Dinner", "reason", "Shorter"))).contains("has guests");
        assertThat(errorOf("cancel_calendar_event", Map.of("id", id, "reason", "Ill"))).contains("has guests");
    }

    // --- helpers

    private static EventDetails at(String title, int hour) {
        return new EventDetails(title, EventTime.hours(DAY.atTime(hour, 0), DAY.atTime(hour + 1, 0)), null, null);
    }

    private void linkGoogle(AppUser member) {
        GoogleOauthToken grant = new GoogleOauthToken();
        grant.setId(member.getEmail());
        grants.save(grant);
    }

    private void note(String calendarId, String use, boolean saidByMember) {
        agent.call("save_calendar_note", Map.of("calendarId", calendarId, "purpose", "A purpose", "use", use, "saidByMember", saidByMember));
    }

    /** In the app, on the calendar's own screen. */
    private ResultActions decideCalendar(AppUser member, String calendarId, String purpose, String use) throws Exception {
        Map<String, Object> decision = new HashMap<>(Map.of("id", calendarId, "use", use));
        decision.put("purpose", purpose);
        return mockMvc.perform(authenticatedPut("/calendar/management/calendars", member).content(toJson(decision)));
    }

    private String addSwimming(String calendarId) {
        return agent.call("add_calendar_event", Map.of("calendarId", calendarId, "title", "Swimming", "start", DAY + "T16:00")).get("id").asText();
    }

    private JsonNode change(String id, Map<String, Object> fields) {
        Map<String, Object> arguments = new HashMap<>(fields);
        arguments.put("id", id);
        arguments.put("reason", "Alex asked for it");
        return agent.call("change_calendar_event", arguments);
    }

    private JsonNode eventsThatDay() {
        return agent.call("get_calendar_events", Map.of("from", DAY.toString(), "to", DAY.toString())).get("events");
    }

    private String errorOf(String tool, Map<String, Object> arguments) {
        var result = agent.callTool(tool, arguments);
        assertThat(result.isError()).isTrue();
        return McpTestClient.textOf(result);
    }

    private JsonNode waitingProposals(AppUser member) throws Exception {
        return objectMapper.readTree(mockMvc.perform(authenticatedGet("/calendar/proposals", member)).andReturn().getResponse().getContentAsString());
    }

    private ResultActions decide(AppUser member, String decision) throws Exception {
        String proposal = waitingProposals(member).at("/0/id").asText();
        return mockMvc.perform(authenticatedPost("/calendar/proposals/%s/%s".formatted(proposal, decision), member));
    }
}
