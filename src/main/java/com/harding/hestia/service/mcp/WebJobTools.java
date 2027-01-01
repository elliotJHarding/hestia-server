package com.harding.hestia.service.mcp;

import com.harding.hestia.dto.area.WebJobDtos.ChatJobInput;
import com.harding.hestia.dto.area.WebJobDtos.WebJobPlanInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.area.JobQuestion;
import com.harding.hestia.service.area.WebJobPlanService;
import com.harding.hestia.service.area.WebJobService;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static com.harding.hestia.service.mcp.McpSchemas.*;

/** The agent writes web jobs for the browser agent, which knows nothing of the household. */
@Component
public class WebJobTools implements McpToolSet {

    private final WebJobPlanService plans;
    private final WebJobService jobs;
    private final McpTools mcpTools;

    public WebJobTools(WebJobPlanService plans, WebJobService jobs, McpTools mcpTools) {
        this.plans = plans;
        this.jobs = jobs;
        this.mcpTools = mcpTools;
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        return tokenClass == AgentTokenClass.MAIN ? List.of(start(), savePlan()) : List.of();
    }

    private SyncToolSpecification start() {
        return mcpTools.record("start_web_job",
                "Gives a job to Hestia's browser, for the member who waits in this chat. The browser's answer comes into the "
                        + "chat by itself, mostly within 2 minutes. Do not wait for it. The outcome in the result says what to "
                        + "tell the member, in one short sentence. STARTED: you are looking now. QUEUED: the browser finishes "
                        + "another job first. NEEDS_APPROVAL: the job is under your reply, and starts when they agree.",
                Map.of("chatId", id("The chatId that ends the member's message."),
                        "brief", string("All that the browser agent will know, at most 1,500 characters. The question to answer, "
                                + "the website when one is known, and the limits that the member gave. No fact about the member "
                                + "or the household that the website does not need."),
                        "onlyLooksUp", bool("True when it only finds something out. It then cannot sign in, book, order, pay or "
                                + "send a form. False for everything else.")),
                List.of("chatId", "brief", "onlyLooksUp"),
                (household, args) -> jobs.startFromChat(household, args.as(ChatJobInput.class)));
    }

    private SyncToolSpecification savePlan() {
        return mcpTools.record("save_web_job_plan",
                "Writes the job that Hestia's browser will do for a todo. Works only in the task that asks for it. The member "
                        + "reads the job, answers the questions, and starts it.",
                Map.of("planId", id("The planId of the task."),
                        "brief", string("All that the browser agent will know, at most 1,500 characters."),
                        "questions", arrayOf("At most 4 questions, only for what the job needs and you could not find.",
                                Map.of("kind", oneOf("How the member answers. ONE_OF and SEVERAL_OF show options to tap, and always "
                                                + "a way to type another answer. AMOUNT is in pounds.", JobQuestion.Kind.values()),
                                        "text", string("The question, clear alone, at most 120 characters."),
                                        "options", array("2 to 6, for ONE_OF and SEVERAL_OF only.", string("At most 40 characters.")),
                                        "suggested", array("Your best guess, selected for the member. Only when you have a basis. "
                                                + "The words of an option, Yes or No, a date like 2027-01-12, a time like 09:30, "
                                                + "or an amount like 120.", string("One answer. Several for SEVERAL_OF only.")),
                                        "because", string("What the guess is based on, in a few words, like 'last time' or "
                                                + "'you paid £110 last year'. Needed with suggested.")),
                                "kind", "text")),
                List.of("planId", "brief"),
                (household, args) -> plans.write(household, args.as(WebJobPlanInput.class)));
    }
}
