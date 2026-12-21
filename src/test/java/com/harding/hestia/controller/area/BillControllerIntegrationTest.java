package com.harding.hestia.controller.area;

import com.harding.hestia.repository.BillRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The Bills area: bills, their state and price changes, and meter readings. */
class BillControllerIntegrationTest extends AreaControllerTestBase {

    private static final LocalDate TODAY = LocalDate.now();

    @Autowired
    private BillRepository billRepository;

    private static final Map<String, Object> ENERGY = Map.of("kind", "ENERGY", "name", "Gas and electricity",
            "provider", "Octopus Energy", "accountNumber", "A-1234 5678", "amount", 120, "frequency", "MONTHLY");

    @Test
    void billsComeByKindThenNameWithTheirYearlyCost() throws Exception {
        created(alex, "/bills", ENERGY);
        created(sam, "/bills", Map.of("kind", "COUNCIL_TAX", "name", "Council tax", "amount", 210.50,
                "frequency", "MONTHLY", "paymentsPerYear", 10));
        created(alex, "/bills", Map.of("kind", "TV_LICENCE", "name", "TV licence", "amount", 174.50,
                "frequency", "ANNUAL", "paymentMonth", 4));

        getAs(alex, "/bills")
                .andExpect(jsonPath("$[*].name").value(contains("Council tax", "Gas and electricity", "TV licence")))
                .andExpect(jsonPath("$[0].yearlyCost").value(2105.00))
                .andExpect(jsonPath("$[1].yearlyCost").value(1440))
                .andExpect(jsonPath("$[2].yearlyCost").value(174.50))
                .andExpect(jsonPath("$[0].lastChange.name").value("Sam"));
    }

    @Test
    void addingAKnownAccountNumberChangesThatBillAndKeepsTheFieldsLeftOut() throws Exception {
        String energy = created(alex, "/bills", ENERGY);

        String again = created(sam, "/bills", Map.of("kind", "ENERGY", "name", "Gas and electricity",
                "accountNumber", "a-12345678", "contractEndsOn", "2027-10-01"));

        assertThat(again).isEqualTo(energy);
        getAs(alex, "/bills")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].contractEndsOn").value("2027-10-01"))
                .andExpect(jsonPath("$[0].provider").value("Octopus Energy"))
                .andExpect(jsonPath("$[0].amount").value(120));
    }

    @Test
    void anAnnouncedPriceBecomesThePriceOnItsDay() throws Exception {
        String energy = created(alex, "/bills", with(ENERGY, Map.of("newAmount", 135, "newAmountFrom",
                TODAY.plusDays(20).toString(), "newAmountBasis", "Octopus email, 16 Dec 2026")));
        getAs(alex, "/bills").andExpect(jsonPath("$[0].amount").value(120));

        billRepository.findById(UUID.fromString(energy)).orElseThrow().setNewAmountFrom(TODAY);

        getAs(alex, "/bills")
                .andExpect(jsonPath("$[0].amount").value(135))
                .andExpect(jsonPath("$[0].newAmount").doesNotExist())
                .andExpect(jsonPath("$[0].newAmountFrom").doesNotExist())
                .andExpect(jsonPath("$[0].newAmountBasis").doesNotExist());
    }

    @Test
    void aContractEndNeedsAMemberAsEarlyAsTheKindsLeadTime() throws Exception {
        String in100Days = TODAY.plusDays(100).toString();
        created(alex, "/bills", Map.of("kind", "MORTGAGE", "name", "Mortgage", "contractEndsOn", in100Days));
        created(alex, "/bills", Map.of("kind", "RENT", "name", "Rent", "contractEndsOn", TODAY.plusDays(50).toString()));
        created(alex, "/bills", Map.of("kind", "BROADBAND", "name", "Broadband", "contractEndsOn", in100Days));
        created(alex, "/bills", Map.of("kind", "WATER", "name", "Water"));

        getAs(alex, "/bills")
                .andExpect(jsonPath("$[*].name").value(contains("Mortgage", "Rent", "Water", "Broadband")))
                .andExpect(jsonPath("$[*].state.state").value(contains("DUE_SOON", "DUE_SOON", "UNKNOWN", "OK")));
    }

    @Test
    void anOpenPaymentTodoMarksTheBillPaymentFailedUntilAMemberPays() throws Exception {
        String water = created(alex, "/bills", Map.of("kind", "WATER", "name", "Water"));
        String pay = created(alex, "/todos", Map.of("title", "Pay the water bill", "kind", "PAYMENT", "billId", water));

        getAs(sam, "/bills").andExpect(jsonPath("$[0].state.state").value("PAYMENT_FAILED"));

        postAs(sam, "/todos/" + pay + "/done", Map.of()).andExpect(status().isOk());

        getAs(alex, "/bills").andExpect(jsonPath("$[0].state.state").value("UNKNOWN"));
    }

    @Test
    void readingsComeNewestFirstAndOnlyOnEnergyOrWaterBills() throws Exception {
        String energy = created(alex, "/bills", ENERGY);
        String broadband = created(alex, "/bills", Map.of("kind", "BROADBAND", "name", "Broadband"));

        created(alex, "/bills/" + energy + "/readings", Map.of("readOn", "2026-11-01", "electricityKwh", 10234));
        created(sam, "/bills/" + energy + "/readings", Map.of("readOn", "2026-12-01", "electricityKwh", 10512, "gasM3", 4021.5));

        getAs(alex, "/bills/" + energy + "/readings")
                .andExpect(jsonPath("$[*].readOn").value(contains("2026-12-01", "2026-11-01")))
                .andExpect(jsonPath("$[0].by").value("Sam"))
                .andExpect(jsonPath("$[0].supplierEstimate").value(false));
        postAs(alex, "/bills/" + broadband + "/readings", Map.of("readOn", "2026-12-01", "electricityKwh", 1))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Only an ENERGY or a WATER bill has meter readings."));
        postAs(alex, "/bills/" + energy + "/readings", Map.of("readOn", "2026-12-01", "waterM3", 1))
                .andExpect(status().isBadRequest());
        postAs(alex, "/bills/" + energy + "/readings", Map.of("readOn", "2026-12-01"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Give at least one reading."));
    }

    @Test
    void deletingABillRemovesItsReadingsAndTodos() throws Exception {
        String energy = created(alex, "/bills", ENERGY);
        String reading = created(alex, "/bills/" + energy + "/readings", Map.of("readOn", "2026-12-01", "gasM3", 4021));
        created(alex, "/todos", Map.of("title", "Send a meter reading", "kind", "METER_READING", "billId", energy));

        deleteAs(sam, "/bills/" + energy).andExpect(status().isNoContent());

        getAs(alex, "/bills").andExpect(jsonPath("$.length()").value(0));
        getAs(alex, "/todos").andExpect(jsonPath("$.length()").value(0));
        deleteAs(alex, "/bills/" + energy + "/readings/" + reading).andExpect(status().isNotFound());
    }

    @Test
    void anotherHouseholdCannotSeeChangeOrDeleteABillOrItsReadings() throws Exception {
        String energy = created(alex, "/bills", ENERGY);
        String reading = created(alex, "/bills/" + energy + "/readings", Map.of("readOn", "2026-12-01", "gasM3", 4021));

        getAs(olly, "/bills").andExpect(jsonPath("$.length()").value(0));
        getAs(olly, "/bills/" + energy + "/readings").andExpect(status().isNotFound());
        putAs(olly, "/bills/" + energy, ENERGY).andExpect(status().isNotFound());
        deleteAs(olly, "/bills/" + energy + "/readings/" + reading).andExpect(status().isNotFound());
        deleteAs(olly, "/bills/" + energy).andExpect(status().isNotFound());
    }

    @Test
    void aBrokenRuleIsABadRequestThatNamesTheField() throws Exception {
        postAs(alex, "/bills", with(ENERGY, Map.of("paymentDay", 32)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("paymentDay must be from 1 to 31, not 32."));
        postAs(alex, "/bills", with(ENERGY, Map.of("paymentMonth", 4)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Only an ANNUAL or QUARTERLY bill has a paymentMonth."));
        postAs(alex, "/bills", with(ENERGY, Map.of("newAmount", 135)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("newAmountFrom is required with newAmount."));
    }
}
