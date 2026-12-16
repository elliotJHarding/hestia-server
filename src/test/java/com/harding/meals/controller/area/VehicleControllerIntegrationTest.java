package com.harding.meals.controller.area;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VehicleControllerIntegrationTest extends AreaControllerTestBase {

    private static final Map<String, Object> GOLF = Map.of(
            "name", "VW Golf", "registration", "AB12 CDE", "mainDriver", "Alex",
            "mileageKm", 28450, "motDue", "2027-01-09", "roadTaxDue", "2027-03-01");

    @Test
    void aMemberAddsAndChangesACarThatTheWholeHouseholdSees() throws Exception {
        String golf = created(alex, "/vehicles", GOLF);

        putAs(sam, "/vehicles/" + golf, with(GOLF, "mileageKm", 29000))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mileageKm").value(29000))
                .andExpect(jsonPath("$.lastChange.by").value("member"))
                .andExpect(jsonPath("$.lastChange.name").value("Sam"));

        getAs(alex, "/vehicles")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].motDue").value("2027-01-09"))
                .andExpect(jsonPath("$[0].mileageKm").value(29000));
    }

    @Test
    void aChangeReplacesEveryField() throws Exception {
        String golf = created(alex, "/vehicles", GOLF);

        putAs(alex, "/vehicles/" + golf, Map.of("name", "VW Golf"))
                .andExpect(jsonPath("$.registration").doesNotExist())
                .andExpect(jsonPath("$.motDue").doesNotExist());
    }

    @Test
    void anotherHouseholdCannotSeeChangeOrDeleteTheCar() throws Exception {
        String golf = created(alex, "/vehicles", GOLF);

        getAs(olly, "/vehicles").andExpect(jsonPath("$.length()").value(0));
        putAs(olly, "/vehicles/" + golf, GOLF).andExpect(status().isNotFound());
        deleteAs(olly, "/vehicles/" + golf).andExpect(status().isNotFound());
    }

    @Test
    void deletingACarLeavesItsInsurancePolicyWithNoCar() throws Exception {
        String golf = created(alex, "/vehicles", GOLF);
        String policy = created(alex, "/insurance-policies",
                Map.of("kind", "CAR", "name", "Golf insurance", "vehicleId", golf));

        deleteAs(alex, "/vehicles/" + golf).andExpect(status().isNoContent());

        getAs(alex, "/vehicles").andExpect(jsonPath("$.length()").value(0));
        getAs(alex, "/insurance-policies")
                .andExpect(jsonPath("$[0].id").value(policy))
                .andExpect(jsonPath("$[0].vehicleId").doesNotExist());
    }

    @Test
    void aBrokenRuleIsABadRequestThatNamesTheField() throws Exception {
        postAs(alex, "/vehicles", with(GOLF, "registration", "X".repeat(201)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("registration has 201 characters. The limit is 200."));
        postAs(alex, "/vehicles", with(GOLF, "name", " "))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail", containsString("name is required")));
    }

    private static Map<String, Object> with(Map<String, Object> body, String field, Object value) {
        Map<String, Object> changed = new HashMap<>(body);
        changed.put(field, value);
        return changed;
    }
}
