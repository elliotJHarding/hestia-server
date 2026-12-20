package com.harding.meals.controller.area;

import com.harding.meals.dto.area.AreaDtos.AgentTodoInput;
import com.harding.meals.entity.area.TodoKind;
import com.harding.meals.service.area.TodoService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import java.time.LocalDate;
import java.util.Map;
import java.util.UUID;

import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TodoControllerIntegrationTest extends AreaControllerTestBase {

    private static final String IN_10_DAYS = LocalDate.now().plusDays(10).toString();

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

        putAs(alex, "/vehicles/" + golf, Map.of("name", "VW Golf", "motDue", LocalDate.now().plusYears(1).toString()));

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
                null, null, "1:abc", "Camden email, 2 Dec 2026");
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
}
