package com.harding.hestia.service.mcp;

import com.harding.hestia.dto.area.WebJobDtos.WebJobPlanInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.service.area.WebJobPlanService;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static com.harding.hestia.service.mcp.McpSchemas.*;

/** The agent writes a web job for the browser agent, which knows nothing of the household. */
@Component
public class WebJobTools implements McpToolSet {

    private final WebJobPlanService plans;
    private final McpTools mcpTools;

    public WebJobTools(WebJobPlanService plans, McpTools mcpTools) {
        this.plans = plans;
        this.mcpTools = mcpTools;
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        return tokenClass == AgentTokenClass.MAIN ? List.of(savePlan()) : List.of();
    }

    private SyncToolSpecification savePlan() {
        return mcpTools.record("save_web_job_plan",
                "Writes the job that Hestia's browser will do for a todo. Works only in the task that asks for it. The member "
                        + "reads the job, answers the questions, and starts it.",
                Map.of("planId", id("The planId of the task."),
                        "brief", string("All that the browser agent will know, at most 1,500 characters."),
                        "questions", array("At most 4 short questions, only for what the job needs and you could not find.",
                                string("One question, at most 200 characters."))),
                List.of("planId", "brief"),
                (household, args) -> plans.write(household, args.as(WebJobPlanInput.class)));
    }
}
