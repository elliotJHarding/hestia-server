package com.harding.hestia.service.mcp;

import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.service.area.LogoService;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static com.harding.hestia.service.mcp.McpSchemas.string;

/** The logo tools, for the main agent only: the agent knows an organisation's website, and Hestia gets its logo. */
@Component
public class LogoTools implements McpToolSet {

    private final LogoService logos;
    private final McpTools mcpTools;

    public LogoTools(LogoService logos, McpTools mcpTools) {
        this.logos = logos;
        this.mcpTools = mcpTools;
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        if (tokenClass != AgentTokenClass.MAIN) {
            return List.of();
        }
        return List.of(
                mcpTools.read("list_missing_logos",
                        "The names on the household's bills, policies, car finance, council and appliances that have "
                                + "no logo yet. An appliance shows its make and model.",
                        Map.of(),
                        (household, args) -> logos.namesWithoutLogo(household)),
                mcpTools.record("save_logo",
                        "Gives an organisation its logo in the app. Hestia gets the logo from the website. Every row "
                                + "that names the organisation then shows it. A second call replaces the logo.",
                        Map.of("name", string("The name as list_missing_logos gives it. For an appliance, only the "
                                        + "make, like 'Bosch': it then serves every appliance of that make."),
                                "website", string("The organisation's own website, like 'octopus.energy'. Use what "
                                        + "you know. Do not take it from an email.")),
                        List.of("name", "website"),
                        (household, args) -> logos.save(household, args.string("name"), args.string("website"))));
    }
}
