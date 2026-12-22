package com.harding.hestia.controller.area;

import com.harding.hestia.dto.area.AreaDtos.AgentQuestionInput;
import com.harding.hestia.entity.area.Question;
import com.harding.hestia.entity.area.QuestionContent.QuickAnswer;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.area.QuestionService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class QuestionControllerIntegrationTest extends AreaControllerTestBase {

    private static final String SHOP_DAY = "Shall I suggest dinners before your Monday shop?";

    @Autowired
    private QuestionService questions;

    @Test
    void bothMembersSeeAHouseholdQuestionWithItsFacts() throws Exception {
        ask("meals.shop-day", SHOP_DAY, null);

        for (AppUser member : List.of(alex, sam)) {
            getAs(member, "/questions")
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].text").value(SHOP_DAY))
                    .andExpect(jsonPath("$[0].status").value("WAITING"))
                    .andExpect(jsonPath("$[0].facts[0]").value("Mon 14 Dec: Tesco collection"))
                    .andExpect(jsonPath("$[0].answers[0].then").value("I will suggest dinners before each Monday."));
        }
    }

    @Test
    void theFirstAnswerCountsAndTheOtherMemberCanChangeIt() throws Exception {
        String id = ask("meals.shop-day", SHOP_DAY, null);

        answer(alex, id, "Yes").andExpect(jsonPath("$.status").value("ANSWERED"));
        answer(sam, id, "No")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.detail").value("Alex already answered: Yes"));
        postAs(sam, "/questions/" + id + "/end", Map.of()).andExpect(status().isConflict());
        getAs(sam, "/questions")
                .andExpect(jsonPath("$[0].answer").value("Yes"))
                .andExpect(jsonPath("$[0].decidedBy").value("Alex"));

        putAs(sam, "/questions/" + id + "/answer", Map.of("answer", "We shop on Thursday"))
                .andExpect(jsonPath("$.answer").value("We shop on Thursday"))
                .andExpect(jsonPath("$.decidedBy").value("Sam"));
    }

    @Test
    void anEndedQuestionDoesNotComeBackWhenTheAgentAsksAgain() throws Exception {
        String id = ask("meals.shop-day", SHOP_DAY, null);
        postAs(alex, "/questions/" + id + "/end", Map.of()).andExpect(status().isOk());

        assertThat(ask("meals.shop-day", "Which day do you shop?", null)).isEqualTo(id);

        getAs(sam, "/questions")
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].text").value(SHOP_DAY))
                .andExpect(jsonPath("$[0].status").value("ENDED"));
    }

    @Test
    void aMemberCanStillAnswerAnEndedQuestion() throws Exception {
        String id = ask("meals.shop-day", SHOP_DAY, null);
        postAs(alex, "/questions/" + id + "/end", Map.of());

        answer(sam, id, "Yes")
                .andExpect(jsonPath("$.status").value("ANSWERED"))
                .andExpect(jsonPath("$.decidedBy").value("Sam"));
    }

    @Test
    void onlyTheNamedMemberSeesAQuestionAboutTheirOwnInbox() throws Exception {
        String id = ask("mail.newsletters", "Shall I ignore the cycling club emails?", "Sam");

        getAs(sam, "/questions").andExpect(jsonPath("$[0].member").value("Sam"));
        getAs(alex, "/questions").andExpect(jsonPath("$.length()").value(0));
        answer(alex, id, "Yes").andExpect(status().isNotFound());
    }

    @Test
    void theSameTopicIsASeparateQuestionForEachMember() {
        String forSam = ask("mail.newsletters", "Shall I ignore the cycling club emails?", "Sam");

        assertThat(ask("mail.newsletters", "Shall I ignore the book club emails?", "Alex")).isNotEqualTo(forSam);
    }

    @Test
    void aFoodQuestionNeedsNoEvidence() throws Exception {
        questions.ask(alex.getFamilyGroup().getUuid(), new AgentQuestionInput(Question.Kind.FOOD_RULES,
                "meals.food-rules", "Is there any food that somebody here must not eat?", null, null, null,
                List.of(new QuickAnswer("Nuts", null), new QuickAnswer("Gluten", null)),
                "I know of no food rules.", null));

        getAs(sam, "/questions")
                .andExpect(jsonPath("$[0].kind").value("FOOD_RULES"))
                .andExpect(jsonPath("$[0].evidence").isEmpty())
                .andExpect(jsonPath("$[0].answers.length()").value(2));
    }

    @Test
    void anotherHouseholdCannotSeeOrAnswerTheQuestion() throws Exception {
        String id = ask("meals.shop-day", SHOP_DAY, null);

        getAs(olly, "/questions").andExpect(jsonPath("$.length()").value(0));
        answer(olly, id, "Yes").andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {
            "Can you confirm at https://tesco.example?",
            "Can you confirm at www.tesco.example?",
            "What is your Tesco password?",
            "What is the PIN for the alarm?",
            "What is your sort code?",
            "What is the one-time code?"})
    void aQuestionWithALinkOrARequestForASecretIsRefused(String text) {
        assertThatThrownBy(() -> ask("meals.trick", text, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageStartingWith("A question cannot");
    }

    @Test
    void aQuestionThatOnlyContainsTheLettersOfASecretIsAccepted() throws Exception {
        ask("house.paint", "Is the pink room Sam's?", null);

        getAs(alex, "/questions").andExpect(jsonPath("$.length()").value(1));
    }

    @Test
    void theAgentCannotFillHomeWithQuestions() {
        for (int i = 0; i < 5; i++) {
            ask("meals.topic-" + i, "Question " + i + "?", null);
        }

        assertThatThrownBy(() -> ask("meals.one-more", "One more?", null))
                .hasMessageContaining("5 questions already wait");
    }

    private String ask(String topic, String text, String member) {
        AgentQuestionInput question = new AgentQuestionInput(null, topic, text, "Based on your last 10 shops",
                "9 of your last 10 shops were on a Monday",
                List.of("Mon 14 Dec: Tesco collection", "Mon 7 Dec: Tesco collection"),
                List.of(new QuickAnswer("Yes", "I will suggest dinners before each Monday."),
                        new QuickAnswer("No", "I will suggest dinners only when you ask.")),
                "I assume that you shop on Monday.", member);
        return questions.ask(alex.getFamilyGroup().getUuid(), question).id().toString();
    }

    private ResultActions answer(AppUser member, String id, String answer) throws Exception {
        return postAs(member, "/questions/" + id + "/answer", Map.of("answer", answer));
    }
}
