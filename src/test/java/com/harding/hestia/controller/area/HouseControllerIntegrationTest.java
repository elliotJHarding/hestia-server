package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.HouseInput;
import com.harding.hestia.service.area.Actor;
import com.harding.hestia.service.area.HouseService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** The House area: the home itself, and its checks, appliances and tradespeople. */
class HouseControllerIntegrationTest extends AreaControllerTestBase {

    @Autowired
    private HouseService houses;

    private static final Map<String, Object> HOME = Map.of(
            "address", "9 Example Close, Wokingham", "postcode", "rg40 1aa", "councilTaxBand", "e",
            "stopcock", "Under the kitchen sink");

    // --- the house

    @Test
    void aHouseholdHasNoHouseUntilAMemberSavesItThenEveryMemberSeesIt() throws Exception {
        getAs(alex, "/house").andExpect(status().isOk()).andExpect(content().string("null"));

        putAs(alex, "/house", HOME)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.postcode").value("RG40 1AA"))
                .andExpect(jsonPath("$.councilTaxBand").value("E"))
                .andExpect(jsonPath("$.pictureMadeAt").doesNotExist())
                .andExpect(jsonPath("$.lastChange.name").value("Alex"));

        getAs(sam, "/house").andExpect(jsonPath("$.stopcock").value("Under the kitchen sink"));
        getAs(olly, "/house").andExpect(content().string("null"));
    }

    @Test
    void aMembersSaveReplacesEveryField() throws Exception {
        putAs(alex, "/house", HOME);

        putAs(sam, "/house", Map.of("address", "9 Example Close, Wokingham"))
                .andExpect(jsonPath("$.stopcock").doesNotExist())
                .andExpect(jsonPath("$.postcode").doesNotExist());
    }

    @Test
    void theAgentKeepsWhatItLeavesOutAndFillsOnlyEmptyFields() throws Exception {
        putAs(alex, "/house", HOME);

        houses.save(alex.getFamilyGroup().getUuid(), house(Map.of(
                "stopcock", "In the garage", "council", "Wokingham Borough Council", "energyRating", "C")), Actor.AGENT);

        getAs(sam, "/house")
                .andExpect(jsonPath("$.stopcock").value("Under the kitchen sink"))
                .andExpect(jsonPath("$.address").value("9 Example Close, Wokingham"))
                .andExpect(jsonPath("$.council").value("Wokingham Borough Council"))
                .andExpect(jsonPath("$.energyRating").value("C"))
                .andExpect(jsonPath("$.lastChange.by").value("agent"));
    }

    @Test
    void aBrokenRuleIsABadRequestThatNamesTheField() throws Exception {
        putAs(alex, "/house", Map.of("councilTaxBand", "J"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("councilTaxBand must be one letter from A to I, not 'J'."));
        putAs(alex, "/house", Map.of("energyScore", 0))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("energyScore must be from 1 to 100, not 0."));
    }

    // --- house items

    @Test
    void itemsComeByKindThenDueDateWithUndatedItemsLast() throws Exception {
        created(alex, "/house-items", Map.of("kind", "CONTACT", "name", "Plumber", "phone", "07700 900123"));
        created(alex, "/house-items", Map.of("kind", "CHECK", "name", "Chimney sweep"));
        created(alex, "/house-items", Map.of("kind", "APPLIANCE", "name", "Washing machine", "dueOn", "2027-03-03"));
        created(sam, "/house-items", Map.of("kind", "CHECK", "name", "Boiler service", "dueOn", "2027-09-01"));

        getAs(alex, "/house-items")
                .andExpect(jsonPath("$[*].name").value(contains("Boiler service", "Chimney sweep", "Washing machine", "Plumber")))
                .andExpect(jsonPath("$[3].state.state").value("UNKNOWN"));
    }

    @Test
    void aCheckWithALastDoneAndARepeatGetsItsDueDate() throws Exception {
        LocalDate serviced = LocalDate.now().minusYears(1).plusDays(10);

        postAs(alex, "/house-items", Map.of("kind", "CHECK", "name", "Boiler service",
                "lastDone", serviced.toString(), "everyMonths", 12))
                .andExpect(jsonPath("$.dueOn").value(serviced.plusMonths(12).toString()))
                .andExpect(jsonPath("$.dueOnSource").value("MEMBER"))
                .andExpect(jsonPath("$.state.state").value("DUE_SOON"));
    }

    @Test
    void addingTheSameKindAndNameChangesThatItemAndKeepsTheFieldsLeftOut() throws Exception {
        String boiler = created(alex, "/house-items", Map.of("kind", "CHECK", "name", "Boiler service",
                "detail", "British Gas", "cost", 95));

        String again = created(sam, "/house-items", Map.of("kind", "CHECK", "name", "boiler  Service",
                "dueOn", "2027-09-01"));
        String appliance = created(sam, "/house-items", Map.of("kind", "APPLIANCE", "name", "Boiler service"));

        assertThat(again).isEqualTo(boiler);
        assertThat(appliance).isNotEqualTo(boiler);
        getAs(alex, "/house-items")
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].detail").value("British Gas"))
                .andExpect(jsonPath("$[0].dueOn").value("2027-09-01"));
    }

    @Test
    void eachKindHasOnlyItsOwnFields() throws Exception {
        postAs(alex, "/house-items", Map.of("kind", "APPLIANCE", "name", "Oven", "everyMonths", 12))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Only a CHECK repeats: leave out everyMonths."));
        postAs(alex, "/house-items", Map.of("kind", "CHECK", "name", "Boiler service", "phone", "0800 111 999"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Only a CONTACT has a phone."));
        postAs(alex, "/house-items", Map.of("kind", "CONTACT", "name", "Plumber", "phone", "call Dave"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("phone must be a phone number: digits, spaces, +, - and brackets."));
    }

    @Test
    void deletingAnItemRemovesItsTodos() throws Exception {
        String boiler = created(alex, "/house-items", Map.of("kind", "CHECK", "name", "Boiler service",
                "dueOn", LocalDate.now().plusDays(10).toString()));
        created(alex, "/todos", Map.of("title", "Clear the boiler cupboard", "houseItemId", boiler));
        getAs(alex, "/todos").andExpect(jsonPath("$.length()").value(2));

        deleteAs(sam, "/house-items/" + boiler).andExpect(status().isNoContent());

        getAs(alex, "/house-items").andExpect(jsonPath("$.length()").value(0));
        getAs(alex, "/todos").andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void anotherHouseholdCannotSeeChangeOrDeleteAnItem() throws Exception {
        String boiler = created(alex, "/house-items", Map.of("kind", "CHECK", "name", "Boiler service"));

        getAs(olly, "/house-items").andExpect(jsonPath("$.length()").value(0));
        putAs(olly, "/house-items/" + boiler, Map.of("kind", "CHECK", "name", "Mine")).andExpect(status().isNotFound());
        deleteAs(olly, "/house-items/" + boiler).andExpect(status().isNotFound());
    }

    private HouseInput house(Map<String, Object> fields) {
        return objectMapper.convertValue(fields, HouseInput.class);
    }
}
