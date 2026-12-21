package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.PolicyInput;
import com.harding.hestia.entity.area.PolicyKind;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.InsurancePolicyService;
import org.springframework.beans.factory.annotation.Autowired;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class InsurancePolicyControllerIntegrationTest extends AreaControllerTestBase {

    @Autowired
    private InsurancePolicyService policies;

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
    void addingAKnownPolicyNumberChangesThatPolicyAndKeepsTheFieldsLeftOut() throws Exception {
        String home = created(alex, "/insurance-policies", Map.of("kind", "HOME", "name", "Home",
                "policyNumber", "HP-123 456", "premium", 240, "premiumFrequency", "ANNUAL"));

        String again = created(sam, "/insurance-policies", Map.of("kind", "HOME", "name", "Home",
                "policyNumber", "hp-123456", "renewalDate", "2027-04-03"));

        assertThat(again).isEqualTo(home);
        getAs(alex, "/insurance-policies")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].renewalDate").value("2027-04-03"))
                .andExpect(jsonPath("$[0].premium").value(240));
    }

    @Test
    void aCarPolicyShowsItsRenewalOnTheCar() throws Exception {
        String golf = created(alex, "/vehicles", Map.of("name", "VW Golf"));
        String policy = created(alex, "/insurance-policies",
                Map.of("kind", "CAR", "name", "Golf insurance", "vehicleId", golf, "renewalDate", "2027-04-03"));

        getAs(sam, "/vehicles")
                .andExpect(jsonPath("$[0].statuses.insurance.date").value("2027-04-03"));
        getAs(sam, "/insurance-policies").andExpect(jsonPath("$[0].vehicleId").value(golf))
                .andExpect(jsonPath("$[0].id").value(policy));
    }

    @Test
    void onlyACarPolicyCanNameACarOfTheSameHousehold() throws Exception {
        String golf = created(alex, "/vehicles", Map.of("name", "VW Golf"));
        String ollysCar = created(olly, "/vehicles", Map.of("name", "Fiesta"));

        postAs(alex, "/insurance-policies", Map.of("kind", "HOME", "name", "Home", "vehicleId", golf))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Only a CAR or BREAKDOWN policy can name a vehicle."));
        postAs(alex, "/insurance-policies", Map.of("kind", "CAR", "name", "Not ours", "vehicleId", ollysCar))
                .andExpect(status().isNotFound());
    }

    @Test
    void aPolicyKeepsTheRenewalPriceBesideThePriceNow() throws Exception {
        created(alex, "/insurance-policies", Map.of("kind", "HOME", "name", "Home", "policyNumber", "HP-1",
                "premium", 287.18, "premiumFrequency", "ANNUAL", "renewalPremium", 326.02));

        created(sam, "/insurance-policies", Map.of("kind", "HOME", "name", "Home", "policyNumber", "HP-1",
                "renewalPremium", 30, "renewalPremiumFrequency", "MONTHLY"));

        getAs(alex, "/insurance-policies")
                .andExpect(jsonPath("$[0].premium").value(287.18))
                .andExpect(jsonPath("$[0].renewalPremium").value(30))
                .andExpect(jsonPath("$[0].renewalPremiumFrequency").value("MONTHLY"));
        postAs(alex, "/insurance-policies", Map.of("kind", "HOME", "name", "Home", "renewalPremium", -1))
                .andExpect(status().isBadRequest());
    }

    @Test
    void theAgentCannotChangeAHelpPhoneThatAMemberSet() throws Exception {
        String rac = created(alex, "/insurance-policies", Map.of("kind", "BREAKDOWN", "name", "RAC",
                "policyNumber", "RAC-1", "helpPhone", "0333 2000 999"));

        assertThatThrownBy(() -> policies.save(alex.getFamilyGroup().getUuid(), null, new PolicyInput(PolicyKind.BREAKDOWN,
                "RAC", null, "RAC-1", null, null, null, null, null, null, null, null, null, null, null, "0800 000 000", null,
                "an email", null, null), Actor.AGENT))
                .hasMessageStartingWith("helpPhone was set by a member, so you cannot change it.");
        getAs(alex, "/insurance-policies")
                .andExpect(jsonPath("$[0].id").value(rac))
                .andExpect(jsonPath("$[0].helpPhone").value("0333 2000 999"))
                .andExpect(jsonPath("$[0].helpPhoneSource").value("MEMBER"));
    }

    @Test
    void aHelpPhoneIsANumberAndOnlyABreakdownPolicyHasBreakdownCover() throws Exception {
        postAs(alex, "/insurance-policies", Map.of("kind", "BREAKDOWN", "name", "RAC", "helpPhone", "call RAC"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("helpPhone must be a phone number: digits, spaces, +, - and brackets."));
        postAs(alex, "/insurance-policies", Map.of("kind", "HOME", "name", "Home", "breakdownCover", Map.of("roadside", true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Only a BREAKDOWN policy has breakdownCover."));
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
