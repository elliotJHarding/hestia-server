package com.harding.meals.controller.area;

import com.harding.meals.entity.area.DateSource;
import com.harding.meals.service.area.Actor;
import com.harding.meals.service.area.VehicleService;
import com.harding.meals.util.VehicleInputBuilder;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import com.harding.meals.dto.area.AreaDtos.VehicleInput;
import com.harding.meals.dto.area.AreaDtos.VehicleView;
import java.time.LocalDate;
import java.util.UUID;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class VehicleControllerIntegrationTest extends AreaControllerTestBase {

    @Autowired
    private VehicleService vehicles;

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
    void addingAKnownRegistrationChangesThatCarAndKeepsTheFieldsLeftOut() throws Exception {
        String golf = created(alex, "/vehicles", GOLF);

        String again = created(sam, "/vehicles", Map.of("name", "VW Golf", "registration", "ab12cde", "motDue", "2027-02-01"));

        assertThat(again).isEqualTo(golf);
        getAs(alex, "/vehicles")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].motDue").value("2027-02-01"))
                .andExpect(jsonPath("$[0].mileageKm").value(28450))
                .andExpect(jsonPath("$[0].registration").value("ab12cde"));
    }

    @Test
    void aMemberKeepsTheSourceOfADateTheyLeaveAloneAndOwnsADateTheyChange() throws Exception {
        String golf = vehicles.save(alex.getFamilyGroup().getUuid(), null, new VehicleInputBuilder().name("VW Golf")
                .motDue(LocalDate.of(2027, 1, 9), DateSource.ESTIMATED).build(), Actor.AGENT).id().toString();

        putAs(alex, "/vehicles/" + golf, Map.of("name", "VW Golf", "motDue", "2027-01-09", "mileageKm", 29000))
                .andExpect(jsonPath("$.motDueSource").value("ESTIMATED"));
        putAs(alex, "/vehicles/" + golf, Map.of("name", "VW Golf", "motDue", "2027-02-01"))
                .andExpect(jsonPath("$.motDueSource").value("MEMBER"));
    }

    @Test
    void aMemberChangeToADateClearsTheAgentsBasisForIt() throws Exception {
        String golf = vehicles.save(alex.getFamilyGroup().getUuid(), null, new VehicleInput("VW Golf", null, null,
                null, null, null, null, null, LocalDate.of(2027, 1, 9), DateSource.EMAIL, "Kwik Fit email, 9 Jan 2026",
                null, null, null, null, null, null, null, null, null, null, null, null, null, null),
                Actor.AGENT).id().toString();

        putAs(alex, "/vehicles/" + golf, Map.of("name", "VW Golf", "motDue", "2027-01-09", "motDueBasis", "ignored"))
                .andExpect(jsonPath("$.motDueBasis").value("Kwik Fit email, 9 Jan 2026"));
        putAs(alex, "/vehicles/" + golf, Map.of("name", "VW Golf", "motDue", "2027-02-01"))
                .andExpect(jsonPath("$.motDueBasis").doesNotExist());
    }

    @Test
    void aSoldCarLeavesTheDatesComingUp() throws Exception {
        created(alex, "/vehicles", Map.of("name", "VW Golf", "motDue", LocalDate.now().plusDays(10).toString(),
                "soldOn", LocalDate.now().minusDays(1).toString()));

        getAs(alex, "/areas/upcoming?days=30").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void theSameRegistrationInAnotherHouseholdIsAnotherCar() throws Exception {
        String golf = created(alex, "/vehicles", GOLF);

        String ollysCar = created(olly, "/vehicles", GOLF);

        assertThat(ollysCar).isNotEqualTo(golf);
        getAs(alex, "/vehicles").andExpect(jsonPath("$.length()").value(1));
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
