package com.harding.hestia.config;

import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.user.AppUser;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.context.TestPropertySource;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Any Google account can sign in, so a signed-in member must not reach endpoints that show secrets.
 * Every endpoint is exposed here, so the test checks the security rule, not the exposure setting.
 */
@TestPropertySource(properties = "management.endpoints.web.exposure.include=*")
class ActuatorExposureIntegrationTest extends BaseControllerTest {

    private AppUser member;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        member = createTestUser(uniqueEmail("member"), "Member");
    }

    @ParameterizedTest
    @ValueSource(strings = {"/actuator/env", "/actuator/heapdump", "/actuator/configprops", "/actuator/beans"})
    void aSignedInMemberCannotReachEndpointsThatShowSecrets(String endpoint) throws Exception {
        mockMvc.perform(authenticatedGet(endpoint, member)).andExpect(status().isForbidden());
    }
}
