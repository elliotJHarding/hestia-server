package com.harding.hestia.controller;

import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.ResultActions;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AgentTokenControllerIntegrationTest extends BaseControllerTest {

    private static final String TOKENS = "/household/agent-tokens";

    private AppUser alex;
    private AppUser sam;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        FamilyGroup household = createTestFamilyGroup("Harding");
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", household);
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", household);
    }

    @Test
    void theTokenTextIsShownOnceWhenIssuedAndNeverListed() throws Exception {
        issue(alex, "MAIN")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.secret", startsWith("hst_")))
                .andExpect(jsonPath("$.token.tokenClass").value("MAIN"))
                .andExpect(jsonPath("$.token.createdBy").value("Alex"));

        mockMvc.perform(authenticatedGet(TOKENS, sam))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].secret").doesNotExist());
    }

    @Test
    void anyMemberOfTheHouseholdCanRevokeAToken() throws Exception {
        String id = idOf(issue(alex, "MAIN"));

        mockMvc.perform(authenticatedDelete(TOKENS + "/" + id, sam)).andExpect(status().isNoContent());

        mockMvc.perform(authenticatedGet(TOKENS, alex)).andExpect(jsonPath("$", empty()));
    }

    @Test
    void aMemberOfAnotherHouseholdCannotRevokeOrSeeTheToken() throws Exception {
        AppUser other = createTestUserWithFamily(uniqueEmail("other"), "Other", createTestFamilyGroup("Other"));
        String id = idOf(issue(alex, "MAIN"));

        mockMvc.perform(authenticatedDelete(TOKENS + "/" + id, other)).andExpect(status().isNotFound());
        mockMvc.perform(authenticatedGet(TOKENS, other)).andExpect(jsonPath("$", empty()));
    }

    @Test
    void aMemberWithNoHouseholdCannotIssueAToken() throws Exception {
        AppUser alone = createTestUser(uniqueEmail("alone"), "Alone");

        issue(alone, "MAIN").andExpect(status().isConflict());
    }

    private ResultActions issue(AppUser member, String tokenClass) throws Exception {
        return mockMvc.perform(authenticatedPost(TOKENS, member).content("{\"tokenClass\":\"%s\"}".formatted(tokenClass)));
    }

    private String idOf(ResultActions issued) throws Exception {
        return objectMapper.readTree(issued.andReturn().getResponse().getContentAsString()).at("/token/id").asText();
    }
}
