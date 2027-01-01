package com.harding.hestia.controller.area;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.service.agent.AgentTokenService;
import com.harding.hestia.service.push.PushSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;

import static org.hamcrest.Matchers.contains;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A member gives a todo to the runner. The runner fetches it, asks for the member, and gives the result. */
class WebJobIntegrationTest extends AreaControllerTestBase {

    private static final String BRIEF = "Book a boiler service at British Gas, on a weekday morning, for at most £130.";
    private static final Map<String, Object> TURN = Map.of("turn", Map.of("id", "t1", "body", "{}", "signature", "abc"));

    @MockitoBean
    private PushSender pushSender;
    @Autowired
    private AgentTokenService tokens;

    private String runner;
    private String todo;

    @BeforeEach
    void setUpRunner() throws Exception {
        runner = tokens.issue(alex, AgentTokenClass.RUNNER).secret();
        todo = created(alex, "/todos", Map.of("title", "Book the boiler service"));
    }

    @Test
    void theRunnerGetsOnlyTheBriefAndTheTodoShowsItsResult() throws Exception {
        String job = ask();
        JsonNode taken = json(asRunner(HttpMethod.POST, "/runner/jobs/next", Map.of()).andExpect(status().isOk()));
        assertThat(taken.properties()).extracting(Map.Entry::getKey).containsExactlyInAnyOrder("id", "brief", "lookUp");
        assertThat(taken.get("brief").asText()).isEqualTo(BRIEF);

        asRunner(HttpMethod.POST, "/runner/jobs/" + job + "/result", Map.of("done", true, "text", "Booked for 12 January."))
                .andExpect(status().isNoContent());

        getAs(sam, "/web-jobs")
                .andExpect(jsonPath("$.available").value(true))
                .andExpect(jsonPath("$.jobs.length()").value(1))
                .andExpect(jsonPath("$.jobs[0].todoId").value(todo))
                .andExpect(jsonPath("$.jobs[0].status").value("DONE"))
                .andExpect(jsonPath("$.jobs[0].result").value("Booked for 12 January."));
        asRunner(HttpMethod.POST, "/runner/jobs/next", Map.of()).andExpect(status().isNoContent());
    }

    @Test
    void onlyTheMemberWhoAskedCanTakeOverThePage() throws Exception {
        String job = ask();
        asRunner(HttpMethod.POST, "/runner/jobs/next", Map.of());
        postAs(alex, "/web-jobs/" + job + "/live-ticket", Map.of()).andExpect(status().isConflict());

        asRunner(HttpMethod.PUT, "/runner/jobs/" + job + "/turn", TURN).andExpect(jsonPath("$.status").value("NEEDS_MEMBER"));

        getAs(alex, "/web-jobs").andExpect(jsonPath("$.jobs[0].turn.signature").value("abc"));
        getAs(sam, "/web-jobs")
                .andExpect(jsonPath("$.jobs[0].status").value("NEEDS_MEMBER"))
                .andExpect(jsonPath("$.jobs[0].turn").isEmpty());
        postAs(alex, "/web-jobs/" + job + "/live-ticket", Map.of()).andExpect(jsonPath("$.ticket").isNotEmpty());
        postAs(sam, "/web-jobs/" + job + "/live-ticket", Map.of()).andExpect(status().isConflict());

        asRunner(HttpMethod.DELETE, "/runner/jobs/" + job + "/turn", Map.of()).andExpect(jsonPath("$.status").value("WORKING"));
        postAs(alex, "/web-jobs/" + job + "/live-ticket", Map.of()).andExpect(status().isConflict());
    }

    @Test
    void theHouseholdSeesTheStepsAndTheMemberWhoAskedCanWatchUntilTheJobEnds() throws Exception {
        String job = ask();
        asRunner(HttpMethod.POST, "/runner/jobs/next", Map.of());
        asRunner(HttpMethod.PUT, "/runner/jobs/" + job + "/watch", TURN).andExpect(jsonPath("$.status").value("WORKING"));
        asRunner(HttpMethod.POST, "/runner/jobs/" + job + "/steps", Map.of("text", "Opened\n“Boiler service”")).andExpect(status().isNoContent());
        asRunner(HttpMethod.POST, "/runner/jobs/" + job + "/steps", Map.of("text", "Filled in “Postcode”"));

        getAs(sam, "/web-jobs")
                .andExpect(jsonPath("$.jobs[0].steps[*].text").value(contains("Opened “Boiler service”", "Filled in “Postcode”")))
                .andExpect(jsonPath("$.jobs[0].watch").isEmpty());
        getAs(alex, "/web-jobs").andExpect(jsonPath("$.jobs[0].watch.signature").value("abc"));
        postAs(alex, "/web-jobs/" + job + "/live-ticket", Map.of()).andExpect(jsonPath("$.ticket").isNotEmpty());
        postAs(sam, "/web-jobs/" + job + "/live-ticket", Map.of()).andExpect(status().isConflict());

        asRunner(HttpMethod.POST, "/runner/jobs/" + job + "/result", Map.of("done", true, "text", "Booked."));
        getAs(alex, "/web-jobs").andExpect(jsonPath("$.jobs[0].watch").isEmpty()).andExpect(jsonPath("$.jobs[0].steps.length()").value(2));
        postAs(alex, "/web-jobs/" + job + "/live-ticket", Map.of()).andExpect(status().isConflict());
    }

    @Test
    void theNotificationNamesTheTodo() throws Exception {
        String phone = "phone-" + alex.getId();
        putAs(alex, "/push/devices", Map.of("token", phone));
        String job = ask();
        asRunner(HttpMethod.POST, "/runner/jobs/next", Map.of());
        asRunner(HttpMethod.PUT, "/runner/jobs/" + job + "/turn", TURN);

        verify(pushSender).send(any(), argThat(message -> message.body().equals("Hestia needs your help to finish this")
                && message.title().equals("Book the boiler service")
                && message.data().get("todoId").equals(todo)));
    }

    @Test
    void aStoppedJobStaysStoppedWhenTheRunnerFinishesLater() throws Exception {
        String job = ask();
        asRunner(HttpMethod.POST, "/runner/jobs/next", Map.of());
        postAs(sam, "/web-jobs/" + job + "/stop", Map.of()).andExpect(jsonPath("$.status").value("STOPPED"));

        asRunner(HttpMethod.GET, "/runner/jobs/" + job, Map.of()).andExpect(jsonPath("$.status").value("STOPPED"));
        asRunner(HttpMethod.POST, "/runner/jobs/" + job + "/result", Map.of("done", true, "text", "Booked."));
        asRunner(HttpMethod.PUT, "/runner/jobs/" + job + "/turn", TURN);

        getAs(alex, "/web-jobs")
                .andExpect(jsonPath("$.jobs[0].status").value("STOPPED"))
                .andExpect(jsonPath("$.jobs[0].result").isEmpty());
    }

    @Test
    void aTodoHasOneJobAtATimeAndARunnerThatRestartsLosesItsJob() throws Exception {
        String lost = ask();
        postAs(sam, "/todos/" + todo + "/web-job", Map.of("brief", BRIEF)).andExpect(status().isBadRequest());

        asRunner(HttpMethod.POST, "/runner/jobs/next", Map.of()).andExpect(jsonPath("$.id").value(lost));
        asRunner(HttpMethod.POST, "/runner/jobs/next", Map.of()).andExpect(status().isNoContent());
        getAs(alex, "/web-jobs").andExpect(jsonPath("$.jobs[0].status").value("FAILED"));

        assertThat(ask()).isNotEqualTo(lost);
        getAs(alex, "/web-jobs").andExpect(jsonPath("$.jobs.length()").value(1));
    }

    @Test
    void aHouseholdWithNoRunnerCannotAsk() throws Exception {
        String other = created(olly, "/todos", Map.of("title", "Book a dentist"));

        getAs(olly, "/web-jobs").andExpect(jsonPath("$.available").value(false));
        postAs(olly, "/todos/" + other + "/web-job", Map.of("brief", "Book it")).andExpect(status().isBadRequest());
    }

    @Test
    void theRunnerTokenOpensNothingElseAndAnotherHouseholdsRunnerCannotReachTheJob() throws Exception {
        String job = ask();
        for (String path : new String[]{"/mcp", "/mcp/reader", "/agent/address"}) {
            asRunner(HttpMethod.POST, path, Map.of()).andExpect(status().isForbidden());
        }
        asRunner(HttpMethod.GET, "/todos", Map.of()).andExpect(status().isUnauthorized());
        String main = tokens.issue(alex, AgentTokenClass.MAIN).secret();
        with(main, HttpMethod.POST, "/runner/jobs/next", Map.of()).andExpect(status().isForbidden());

        String others = tokens.issue(olly, AgentTokenClass.RUNNER).secret();
        with(others, HttpMethod.POST, "/runner/jobs/next", Map.of()).andExpect(status().isNoContent());
        with(others, HttpMethod.GET, "/runner/jobs/" + job, Map.of()).andExpect(status().isNotFound());
        postAs(olly, "/web-jobs/" + job + "/stop", Map.of()).andExpect(status().isNotFound());
    }

    private String ask() throws Exception {
        return json(postAs(alex, "/todos/" + todo + "/web-job", Map.of("brief", BRIEF)).andExpect(status().isOk())).get("id").asText();
    }

    private ResultActions asRunner(HttpMethod method, String url, Object body) throws Exception {
        return with(runner, method, url, body);
    }

    private ResultActions with(String token, HttpMethod method, String url, Object body) throws Exception {
        return mockMvc.perform(request(method, url).header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }
}
