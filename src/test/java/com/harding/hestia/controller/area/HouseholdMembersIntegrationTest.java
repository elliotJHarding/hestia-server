package com.harding.hestia.controller.area;

import com.harding.hestia.entity.user.AppUser;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Joining a household with its invite code, and who is in it. */
class HouseholdMembersIntegrationTest extends AreaControllerTestBase {

    @Test
    void aNewMemberJoinsWithTheCodeAndSeesTheHousehold() throws Exception {
        created(alex, "/todos", Map.of("title", "Renew the passports"));
        AppUser robin = createTestUser(uniqueEmail("robin"), "Robin");

        postAs(robin, "/familyGroup/" + alex.getFamilyGroup().getUuid(), Map.of())
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.uuid").value(alex.getFamilyGroup().getUuid().toString()))
                .andExpect(jsonPath("$.users.length()").value(2));

        getAs(robin, "/todos").andExpect(jsonPath("$[0].title").value("Renew the passports"));
        getAs(robin, "/household/members")
                .andExpect(jsonPath("$[*].name").value(contains("Robin", "Alex", "Sam")))
                .andExpect(jsonPath("$[*].you").value(contains(true, false, false)));
    }

    @Test
    void aMemberOfAnotherHouseholdCannotJoin() throws Exception {
        postAs(olly, "/familyGroup/" + alex.getFamilyGroup().getUuid(), Map.of()).andExpect(status().isConflict());

        getAs(alex, "/household/members").andExpect(jsonPath("$.length()").value(2));
    }

    @Test
    void anUnknownCodeJoinsNothing() throws Exception {
        AppUser robin = createTestUser(uniqueEmail("robin"), "Robin");

        postAs(robin, "/familyGroup/" + UUID.randomUUID(), Map.of()).andExpect(status().isNotFound());
        postAs(robin, "/familyGroup/not-a-code", Map.of()).andExpect(status().isBadRequest());
    }

    @Test
    void aMemberWithNoHouseholdSeesNobodyElse() throws Exception {
        AppUser robin = createTestUser(uniqueEmail("robin"), "Robin");
        createTestUser(uniqueEmail("kim"), "Kim");

        getAs(robin, "/familyGroup").andExpect(jsonPath("$.users.length()").value(0));
        getAs(robin, "/household/members").andExpect(jsonPath("$[*].name").value(contains("Robin")));
    }
}
