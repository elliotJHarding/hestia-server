package com.harding.hestia.controller.area;

import com.harding.hestia.entity.user.AppUser;
import org.junit.jupiter.api.Test;

import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;

/** Who is in a household. HouseholdControllerIntegrationTest covers how they get in. */
class HouseholdMembersIntegrationTest extends AreaControllerTestBase {

    @Test
    void aMemberSeesThemselvesFirstThenTheOthers() throws Exception {
        getAs(sam, "/household/members")
                .andExpect(jsonPath("$[*].name").value(contains("Sam", "Alex")))
                .andExpect(jsonPath("$[*].you").value(contains(true, false)));
    }

    @Test
    void aMemberWithNoHouseholdSeesNobodyElse() throws Exception {
        AppUser robin = createTestUser(uniqueEmail("robin"), "Robin");
        createTestUser(uniqueEmail("kim"), "Kim");

        getAs(robin, "/familyGroup").andExpect(jsonPath("$.users.length()").value(0));
        getAs(robin, "/household/members").andExpect(jsonPath("$[*].name").value(contains("Robin")));
    }
}
