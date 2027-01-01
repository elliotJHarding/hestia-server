package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.AgentTodoInput;
import com.harding.hestia.entity.area.TodoKind;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.TodoService;
import com.harding.hestia.service.push.PushMessage;
import com.harding.hestia.service.push.PushSender;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.contains;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TodoControllerIntegrationTest extends AreaControllerTestBase {

    private static final String IN_10_DAYS = LocalDate.now().plusDays(10).toString();
    private static final String IN_150_DAYS = LocalDate.now().plusDays(150).toString();
    private static final String NEXT_YEAR = LocalDate.now().plusYears(1).toString();

    @MockitoBean
    private PushSender pushSender;
    @Autowired
    private TodoService todos;

    @Test
    void aNearMotMakesATodoThatClosesItselfWhenTheDateMovesOn() throws Exception {
        String golf = created(alex, "/vehicles", Map.of("name", "VW Golf", "motDue", IN_10_DAYS));

        getAs(sam, "/todos")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Book an MOT"))
                .andExpect(jsonPath("$[0].kind").value("MOT"))
                .andExpect(jsonPath("$[0].origin").value("RULE"))
                .andExpect(jsonPath("$[0].vehicleId").value(golf))
                .andExpect(jsonPath("$[0].dueOn").value(IN_10_DAYS));

        putAs(alex, "/vehicles/" + golf, Map.of("name", "VW Golf", "motDue", NEXT_YEAR));

        getAs(sam, "/todos")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].closedBecause").value("NOT_NEEDED"));
    }

    @Test
    void aRuleTodoThatAMemberClosedStaysClosed() throws Exception {
        created(alex, "/vehicles", Map.of("name", "VW Golf", "serviceDue", IN_10_DAYS));
        String service = json(getAs(alex, "/todos")).get(0).get("id").asText();

        postAs(sam, "/todos/" + service + "/done", Map.of()).andExpect(jsonPath("$.closedBy").value("Sam"));

        getAs(alex, "/todos")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].closedBecause").value("DONE"));
    }

    @Test
    void roadTaxOnDirectDebitMakesNoTodo() throws Exception {
        created(alex, "/vehicles", Map.of("name", "VW Golf", "roadTaxDue", IN_10_DAYS, "roadTaxDirectDebit", true));

        getAs(alex, "/todos").andExpect(jsonPath("$.length()").value(0));
        getAs(alex, "/vehicles")
                .andExpect(jsonPath("$[0].statuses.roadTax.state").value("DUE_SOON"))
                .andExpect(jsonPath("$[0].statuses.roadTax.tone").value("OK"));
    }

    @Test
    void anOpenPaymentTodoMarksItsPolicyUnpaidUntilAMemberPays() throws Exception {
        String golf = created(alex, "/vehicles", Map.of("name", "VW Golf"));
        String cover = created(alex, "/insurance-policies", Map.of("kind", "CAR", "name", "Golf insurance",
                "vehicleId", golf, "renewalDate", LocalDate.now().plusYears(1).toString()));
        String pay = created(alex, "/todos", Map.of("title", "Pay Aviva", "kind", "PAYMENT", "policyId", cover,
                "amount", 363.94));

        getAs(sam, "/insurance-policies").andExpect(jsonPath("$[0].state.state").value("PAYMENT_FAILED"));
        getAs(sam, "/vehicles").andExpect(jsonPath("$[0].statuses.insurance.tone").value("PROBLEM"));

        postAs(sam, "/todos/" + pay + "/done", Map.of()).andExpect(status().isOk());

        getAs(alex, "/insurance-policies").andExpect(jsonPath("$[0].state.state").value("OK"));
        postAs(alex, "/todos/" + pay + "/reopen", Map.of()).andExpect(jsonPath("$.closedOn").doesNotExist());
        getAs(alex, "/insurance-policies").andExpect(jsonPath("$[0].state.state").value("PAYMENT_FAILED"));
    }

    @Test
    void aRemovedAgentTodoDoesNotComeBackFromTheSameEmail() throws Exception {
        UUID household = alex.getFamilyGroup().getUuid();
        AgentTodoInput fine = new AgentTodoInput("Pay the Camden parking fine", null, TodoKind.FINE, null, null,
                null, null, null, null, null, "1:abc", "Camden email, 2 Dec 2026");
        String id = todos.addFromAgent(household, fine).id().toString();
        String own = created(alex, "/todos", Map.of("title", "Buy screenwash"));

        deleteAs(sam, "/todos/" + id).andExpect(status().isNoContent());
        deleteAs(sam, "/todos/" + own).andExpect(status().isNoContent());
        todos.addFromAgent(household, fine);

        getAs(alex, "/todos")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].id").value(id))
                .andExpect(jsonPath("$[0].closedBecause").value("NOT_NEEDED"));
    }

    @Test
    void anotherHouseholdCannotSeeOrCloseTheTodos() throws Exception {
        String todo = created(alex, "/todos", Map.of("title", "Renew the passports"));

        getAs(olly, "/todos").andExpect(jsonPath("$.length()").value(0));
        postAs(olly, "/todos/" + todo + "/done", Map.of()).andExpect(status().isNotFound());
        postAs(olly, "/todos", Map.of("title", "Not ours", "vehicleId", created(alex, "/vehicles", Map.of("name", "Golf"))))
                .andExpect(status().isNotFound());
    }

    @Test
    void aNearHouseCheckMakesAServiceTodoThatClosesItselfWhenTheDateMovesOn() throws Exception {
        String boiler = created(alex, "/house-items", Map.of("kind", "CHECK", "name", "Boiler service", "dueOn", IN_10_DAYS));

        getAs(sam, "/todos")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Book the boiler service"))
                .andExpect(jsonPath("$[0].kind").value("SERVICE"))
                .andExpect(jsonPath("$[0].houseItemId").value(boiler));

        putAs(alex, "/house-items/" + boiler, Map.of("kind", "CHECK", "name", "Boiler service", "dueOn", NEXT_YEAR));

        getAs(sam, "/todos").andExpect(jsonPath("$[0].closedBecause").value("NOT_NEEDED"));
    }

    @Test
    void aWarrantyThatEndsSoonMakesATodoAndOneThatEndedDoesNot() throws Exception {
        created(alex, "/house-items", Map.of("kind", "APPLIANCE", "name", "Washing machine", "dueOn", IN_10_DAYS));
        created(alex, "/house-items", Map.of("kind", "APPLIANCE", "name", "Oven",
                "dueOn", LocalDate.now().minusDays(5).toString()));

        getAs(sam, "/todos")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].title").value("Check the washing machine before its warranty ends"))
                .andExpect(jsonPath("$[0].kind").value("WARRANTY"));
    }

    @Test
    void aBillContractEndMakesARenewalTodoWithinTheBillsLeadTime() throws Exception {
        String mortgage = created(alex, "/bills", Map.of("kind", "MORTGAGE", "name", "Mortgage", "contractEndsOn", IN_150_DAYS));
        created(alex, "/bills", Map.of("kind", "BROADBAND", "name", "Fibre", "contractEndsOn", IN_150_DAYS));
        created(alex, "/bills", Map.of("kind", "MOBILE", "name", "Phones", "contractEndsOn", IN_10_DAYS));

        getAs(sam, "/todos")
                .andExpect(jsonPath("$[*].title").value(contains("Compare mobile deals", "Find a new mortgage deal")))
                .andExpect(jsonPath("$[*].kind").value(contains("RENEWAL", "RENEWAL")))
                .andExpect(jsonPath("$[1].billId").value(mortgage));
    }

    @Test
    void aRuleTodoAboutALongNameIsStillOneShortLine() throws Exception {
        created(alex, "/house-items", Map.of("kind", "CHECK", "dueOn", IN_10_DAYS,
                "name", "Annual service of the air source heat pump and the hot water cylinder"));

        String title = json(getAs(alex, "/todos")).at("/0/title").asText();

        assertThat(title).hasSizeLessThanOrEqualTo(60).startsWith("Book the annual service of the air").endsWith("…");
    }

    @Test
    void aTodoNamesAtMostOneItem() throws Exception {
        String golf = created(alex, "/vehicles", Map.of("name", "VW Golf"));
        String water = created(alex, "/bills", Map.of("kind", "WATER", "name", "Water"));

        postAs(alex, "/todos", Map.of("title", "Pay", "vehicleId", golf, "billId", water))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("A todo can name one of vehicleId, policyId, houseItemId, billId and tripId."));
    }

    @Test
    void aMemberGivesATodoToAnotherWhoHearsWhichOne() throws Exception {
        hasPhone(sam, "sams-phone");
        String todo = created(alex, "/todos", Map.of("title", "Book an eye test"));

        putAs(alex, "/todos/" + todo + "/assignee", Map.of("memberId", sam.getId()))
                .andExpect(jsonPath("$.assignee.name").value("Sam"));

        getAs(sam, "/todos").andExpect(jsonPath("$[0].assignee.id").value(sam.getId()));
        verify(pushSender).send(List.of("sams-phone"),
                new PushMessage("Book an eye test", "Alex gave you this todo", Map.of("screen", "todos", "todoId", todo)));

        putAs(sam, "/todos/" + todo + "/assignee", new HashMap<>()).andExpect(jsonPath("$.assignee").doesNotExist());
    }

    @Test
    void aMemberWhoTakesATodoHearsNothing() throws Exception {
        hasPhone(alex, "alexs-phone");
        String todo = created(alex, "/todos", Map.of("title", "Book an eye test"));

        putAs(alex, "/todos/" + todo + "/assignee", Map.of("memberId", alex.getId())).andExpect(status().isOk());

        verify(pushSender, never()).send(any(), any());
    }

    @Test
    void onlyAMemberOfTheHouseholdCanGetATodo() throws Exception {
        String todo = created(alex, "/todos", Map.of("title", "Book an eye test"));

        putAs(alex, "/todos/" + todo + "/assignee", Map.of("memberId", olly.getId())).andExpect(status().isNotFound());
        putAs(olly, "/todos/" + todo + "/assignee", Map.of("memberId", olly.getId())).andExpect(status().isNotFound());
    }

    @Test
    void aChangeToTheWordsKeepsTheAssignee() throws Exception {
        String todo = created(alex, "/todos", Map.of("title", "Book an eye test"));
        putAs(alex, "/todos/" + todo + "/assignee", Map.of("memberId", sam.getId()));

        putAs(alex, "/todos/" + todo, Map.of("title", "Book two eye tests"))
                .andExpect(jsonPath("$.title").value("Book two eye tests"))
                .andExpect(jsonPath("$.assignee.name").value("Sam"));
    }

    @Test
    void eachMemberHasTheirOwnChatAboutATodo() throws Exception {
        String todo = created(alex, "/todos", Map.of("title", "Book an eye test"));
        Map<String, String> aboutTheTodo = Map.of("todoId", todo);

        String chat = created(alex, "/chat/conversations", aboutTheTodo);

        assertThat(created(alex, "/chat/conversations", aboutTheTodo)).isEqualTo(chat);
        assertThat(created(sam, "/chat/conversations", aboutTheTodo)).isNotEqualTo(chat);
        getAs(alex, "/chat/conversations")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].todoId").value(todo))
                .andExpect(jsonPath("$[0].title").value("Book an eye test"));
        postAs(olly, "/chat/conversations", aboutTheTodo).andExpect(status().isNotFound());
    }

    private void hasPhone(AppUser member, String token) throws Exception {
        putAs(member, "/push/devices", Map.of("token", token));
    }
}
