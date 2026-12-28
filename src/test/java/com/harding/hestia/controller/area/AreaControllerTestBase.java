package com.harding.hestia.controller.area;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.test.web.servlet.ResultActions;

import java.util.HashMap;
import java.util.Map;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A household of Alex and Sam, and Olly from another household. Each test rolls back. */
public abstract class AreaControllerTestBase extends BaseControllerTest {

    protected AppUser alex;
    protected AppUser sam;
    protected AppUser olly;

    @BeforeEach
    void setUpHouseholds() {
        super.baseSetUp();
        FamilyGroup household = createTestFamilyGroup("Harding");
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", household);
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", household);
        olly = createTestUserWithFamily(uniqueEmail("olly"), "Olly", createTestFamilyGroup("Other"));
    }

    protected ResultActions getAs(AppUser member, String url) throws Exception {
        return mockMvc.perform(authenticatedGet(url, member));
    }

    protected ResultActions postAs(AppUser member, String url, Object body) throws Exception {
        return mockMvc.perform(authenticatedPost(url, member).content(toJson(body)));
    }

    protected ResultActions putAs(AppUser member, String url, Object body) throws Exception {
        return mockMvc.perform(authenticatedPut(url, member).content(toJson(body)));
    }

    protected ResultActions deleteAs(AppUser member, String url) throws Exception {
        return mockMvc.perform(authenticatedDelete(url, member));
    }

    /** Posts a body that must be accepted, and gives back the new item's id. */
    protected String created(AppUser member, String url, Object body) throws Exception {
        return json(postAs(member, url, body).andExpect(status().isOk())).get("id").asText();
    }

    /** A copy of a request body with some fields changed. */
    protected static Map<String, Object> with(Map<String, Object> body, Map<String, Object> changes) {
        Map<String, Object> changed = new HashMap<>(body);
        changed.putAll(changes);
        return changed;
    }

    protected JsonNode json(ResultActions result) throws Exception {
        return objectMapper.readTree(result.andReturn().getResponse().getContentAsString());
    }
}
