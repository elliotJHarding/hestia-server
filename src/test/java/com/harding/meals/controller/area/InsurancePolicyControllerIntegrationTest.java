package com.harding.meals.controller.area;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InsurancePolicyControllerIntegrationTest extends AreaControllerTestBase {

    @Test
    void policiesComeByRenewalDateWithUndatedPoliciesLast() throws Exception {
        created(alex, "/insurance-policies", Map.of("kind", "LIFE", "name", "Life cover"));
        created(alex, "/insurance-policies", Map.of("kind", "HOME", "name", "Home", "renewalDate", "2027-04-03"));
        created(sam, "/insurance-policies", Map.of("kind", "TRAVEL", "name", "Travel", "renewalDate", "2027-01-14",
                "premium", 89.50, "premiumFrequency", "ANNUAL"));

        getAs(alex, "/insurance-policies")
                .andExpect(jsonPath("$[*].name").value(org.hamcrest.Matchers.contains("Travel", "Home", "Life cover")))
                .andExpect(jsonPath("$[0].premium").value(89.50))
                .andExpect(jsonPath("$[0].lastChange.name").value("Sam"));
    }

    @Test
    void aCarPolicyShowsItsRenewalOnTheCar() throws Exception {
        String golf = created(alex, "/vehicles", Map.of("name", "VW Golf"));
        String policy = created(alex, "/insurance-policies",
                Map.of("kind", "CAR", "name", "Golf insurance", "vehicleId", golf, "renewalDate", "2027-04-03"));

        getAs(sam, "/vehicles")
                .andExpect(jsonPath("$[0].insurancePolicyId").value(policy))
                .andExpect(jsonPath("$[0].insuranceRenewal").value("2027-04-03"));
    }

    @Test
    void onlyACarPolicyCanNameACarOfTheSameHousehold() throws Exception {
        String golf = created(alex, "/vehicles", Map.of("name", "VW Golf"));
        String ollysCar = created(olly, "/vehicles", Map.of("name", "Fiesta"));

        postAs(alex, "/insurance-policies", Map.of("kind", "HOME", "name", "Home", "vehicleId", golf))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Only a CAR policy can name a vehicle."));
        postAs(alex, "/insurance-policies", Map.of("kind", "CAR", "name", "Not ours", "vehicleId", ollysCar))
                .andExpect(status().isNotFound());
    }

    @Test
    void anotherHouseholdCannotSeeChangeOrDeleteThePolicy() throws Exception {
        String home = created(alex, "/insurance-policies", Map.of("kind", "HOME", "name", "Home"));

        getAs(olly, "/insurance-policies").andExpect(jsonPath("$.length()").value(0));
        putAs(olly, "/insurance-policies/" + home, Map.of("kind", "HOME", "name", "Mine")).andExpect(status().isNotFound());
        deleteAs(olly, "/insurance-policies/" + home).andExpect(status().isNotFound());

        deleteAs(sam, "/insurance-policies/" + home).andExpect(status().isNoContent());
        getAs(alex, "/insurance-policies").andExpect(jsonPath("$.length()").value(0));
    }
}
