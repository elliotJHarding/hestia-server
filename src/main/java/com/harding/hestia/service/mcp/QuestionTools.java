package com.harding.hestia.service.mcp;

import com.harding.hestia.dto.area.AreaDtos.AgentQuestionInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.area.Question;
import com.harding.hestia.service.area.QuestionService;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static com.harding.hestia.service.mcp.McpSchemas.*;
import static java.util.Map.entry;

/** The agent asks the household a question on Home, and reads the answers. Only a member can answer. */
@Component
public class QuestionTools implements McpToolSet {

    private final QuestionService questions;
    private final McpTools mcpTools;

    public QuestionTools(QuestionService questions, McpTools mcpTools) {
        this.questions = questions;
        this.mcpTools = mcpTools;
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        if (tokenClass != AgentTokenClass.MAIN) {
            return List.of();
        }
        return List.of(
                mcpTools.read("list_questions",
                        "The questions that you asked the household, with the answers. An ANSWERED question is a fact "
                                + "from a member: it wins over your guess. WAITING: work from your guess. ENDED: a "
                                + "member does not want this question, so keep to your guess and do not ask in "
                                + "another way. When member is set, the answer is private to that member.",
                        Map.of(),
                        (household, args) -> questions.list(household)),
                mcpTools.record("ask_member",
                        "Asks the household one question on Home, for work that you do outside a chat. Ask only when "
                                + "you have evidence and the answer changes what you do. Nobody has to answer: work "
                                + "from your guess until then. If you already asked about the topic, you get that "
                                + "question back with its answer, and nothing changes.",
                        Map.ofEntries(
                                entry("kind", oneOf("CHOICE, the default, or FOOD_RULES for allergies and foods to "
                                        + "avoid. FOOD_RULES takes several answers and needs no evidence, "
                                        + "no finding, no facts and no then.", Question.Kind.values())),
                                entry("topic", string("What the answer settles, as area.subject, like 'meals.shop-day'. "
                                        + "One topic is asked once.")),
                                entry("text", string("The question, in one short sentence, like 'Shall I suggest "
                                        + "dinners before your Monday shop?'")),
                                entry("evidence", string("What it is based on, as one short line, like 'Based on your "
                                        + "last 10 shops'.")),
                                entry("finding", string("What the facts show, as one short line, like '9 of your last "
                                        + "10 shops were on a Monday'.")),
                                entry("facts", array("The facts behind it, one short line for each, at most 20, like "
                                        + "'Mon 14 Dec: Tesco collection'. A member reads them to check you.",
                                        string("One fact."))),
                                entry("answers", arrayOf("2 to 5 quick answers, or up to 12 food rules. A member can always type their own.",
                                        Map.of("answer", string("The words on the button, at most 3 words, like 'Yes'."),
                                                "then", string("What you do after this answer, as one sentence to "
                                                        + "the member, like 'I will suggest dinners before each "
                                                        + "Monday.' Promise only what you can do.")),
                                        "answer")),
                                entry("guess", string("What you assume until a member answers, as one sentence, like "
                                        + "'I assume that you shop on Monday.'")),
                                entry("member", string("The name of the one member that it is for, when it is about "
                                        + "their own inbox or calendar. Leave it out for a household question."))),
                        List.of("topic", "text", "answers", "guess"),
                        (household, args) -> questions.ask(household, args.as(AgentQuestionInput.class))));
    }
}
