package com.harding.hestia.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.controller.area.AreaControllerTestBase;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.util.TestAgents;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Robin gets into a household with an invite: Alex's own household, or a new one that the operator opens. */
@TestPropertySource(properties = "hestia.operators=operator@test.local, second@test.local")
class HouseholdControllerIntegrationTest extends AreaControllerTestBase {

    @Autowired
    private TestAgents agents;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private EntityManager entityManager;

    private AppUser robin;
    private AppUser operator;

    @BeforeEach
    void setUpPeople() {
        robin = createTestUser(uniqueEmail("robin"), "Robin");
        operator = createTestUser("operator@test.local", "Olive");
    }

    @Test
    void anInvitedPersonSeesWhoAsksThenJoinsAndSeesTheHousehold() throws Exception {
        created(alex, "/todos", Map.of("title", "Renew the passports"));
        alex.getPublicDetails().setPictureUrl("https://pictures.test/alex");
        String code = inviteFrom(alex);

        mockMvc.perform(get("/invites/" + code))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invitedBy").value("Alex"))
                .andExpect(jsonPath("$.invitedByPictureUrl").value("https://pictures.test/alex"))
                .andExpect(jsonPath("$.opensHousehold").value(false));
        accept(code, robin, 204);

        getAs(robin, "/todos").andExpect(jsonPath("$[0].title").value("Renew the passports"));
        getAs(robin, "/household/members").andExpect(jsonPath("$[*].name").value(contains("Robin", "Alex", "Sam")));
    }

    @Test
    void theNewHouseholdCountsAtOnceInASessionFromBeforeTheInvite() throws Exception {
        String code = inviteFrom(alex);
        entityManager.flush();
        // A web session holds the member as they were at the sign-in.
        entityManager.detach(robin);

        accept(code, robin, 204);

        assertThat(robin.getFamilyGroup()).isNull();
        getAs(robin, "/household").andExpect(jsonPath("$.joined").value(true));
    }

    @Test
    void anInviteWorksForOnePersonOnly() throws Exception {
        String code = inviteFrom(alex);
        accept(code, robin, 204);
        accept(code, robin, 204);

        accept(code, createTestUser(uniqueEmail("kim"), "Kim"), 404);
        mockMvc.perform(get("/invites/" + code)).andExpect(status().isNotFound());
    }

    @Test
    void anOldInviteDoesNotWork() throws Exception {
        String code = inviteFrom(alex);
        jdbc.update("update household_invite set expires_at = timestamp '2026-01-01 00:00:00'");
        entityManager.clear();

        accept(code, robin, 404);
    }

    @Test
    void aMemberOfAnotherHouseholdCannotJoin() throws Exception {
        accept(inviteFrom(alex), olly, 409);

        getAs(alex, "/household/members").andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void nobodyAcceptsAnInviteWithoutASignIn() throws Exception {
        mockMvc.perform(post("/invites/" + inviteFrom(alex) + "/accept")).andExpect(status().is4xxClientError());
    }

    @Test
    void theHouseholdsUuidIsNotAnInvite() throws Exception {
        postAs(robin, "/familyGroup/" + alex.getFamilyGroup().getUuid(), Map.of()).andExpect(status().isGone());
        accept(alex.getFamilyGroup().getUuid().toString(), robin, 404);

        getAs(robin, "/household").andExpect(jsonPath("$.joined").value(false));
    }

    @Test
    void theOperatorOpensAnEmptyHousehold() throws Exception {
        JsonNode invite = json(postAs(operator, "/households", Map.of()).andExpect(status().isCreated()));

        accept(codeIn(invite.path("link").asText()), robin, 204);

        assertThat(reloaded(robin).getFamilyGroup()).isNotNull().isNotEqualTo(operator.getFamilyGroup());
        getAs(robin, "/household/members").andExpect(jsonPath("$[*].name").value(contains("Robin")));
    }

    @Test
    void otherMembersCannotOpenAHousehold() throws Exception {
        postAs(alex, "/households", Map.of()).andExpect(status().isForbidden());
        getAs(alex, "/household").andExpect(jsonPath("$.operator").value(false));
        getAs(operator, "/household").andExpect(jsonPath("$.operator").value(true));
    }

    @Test
    void anOperatorsEmailThatGoogleDidNotVerifyOpensNothing() throws Exception {
        operator.getPublicDetails().setEmailVerified(false);

        postAs(operator, "/households", Map.of()).andExpect(status().isForbidden());
    }

    @Test
    void theStatusNamesThePersonWhoRunsHestiaAndTheMembersOwnEmail() throws Exception {
        operator.getPublicDetails().setGivenName("Liv");

        getAs(robin, "/household")
                .andExpect(jsonPath("$.runBy").value("Liv"))
                .andExpect(jsonPath("$.email").value(robin.getEmail()));
    }

    @Test
    void theWelcomeStepsWaitUntilTheMemberFinishesThem() throws Exception {
        getAs(alex, "/household").andExpect(jsonPath("$.needsWelcome").value(false));
        accept(inviteFrom(alex), robin, 204);
        getAs(robin, "/household")
                .andExpect(jsonPath("$.joined").value(true))
                .andExpect(jsonPath("$.needsWelcome").value(true));

        postAs(robin, "/household/welcomed", Map.of()).andExpect(status().isNoContent());

        getAs(robin, "/household").andExpect(jsonPath("$.needsWelcome").value(false));
    }

    @Test
    void theStatusSaysWhetherTheHouseholdHasItsAgent() throws Exception {
        agents.takeFrom(olly.getFamilyGroup());

        getAs(alex, "/household").andExpect(jsonPath("$.agentReady").value(true));
        getAs(olly, "/household").andExpect(jsonPath("$.agentReady").value(false));
        getAs(robin, "/household").andExpect(jsonPath("$.agentReady").value(false));
    }

    private String inviteFrom(AppUser member) throws Exception {
        return codeIn(json(postAs(member, "/household/invites", Map.of()).andExpect(status().isCreated())).path("link").asText());
    }

    private void accept(String code, AppUser member, int expectedStatus) throws Exception {
        postAs(member, "/invites/" + code + "/accept", Map.of()).andExpect(status().is(expectedStatus));
    }

    private AppUser reloaded(AppUser member) {
        return appUserRepository.findById(member.getId()).orElseThrow();
    }

    private static String codeIn(String link) {
        assertThat(link).startsWith("https://hestia.elliotharding.dev/join/");
        return link.substring(link.lastIndexOf('/') + 1);
    }
}
