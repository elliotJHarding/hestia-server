package com.harding.hestia.service.mcp;

import com.harding.hestia.dto.preference.PreferenceDtos.PreferenceInput;
import com.harding.hestia.dto.preference.PreferenceDtos.PreferenceView;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.service.agent.UnattendedWork;
import com.harding.hestia.service.area.PreferenceService;
import com.harding.hestia.service.chat.MemberRequests;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static com.harding.hestia.service.mcp.McpSchemas.string;

/**
 * What the agent learns about how the members like things. It keeps one only when a member surely said it: one chat
 * waits, and no mail was read in it. Everything else is a suggestion that a member accepts in the app, because an
 * email could have put it there.
 */
@Component
public class PreferenceTools implements McpToolSet {

    private final PreferenceService preferences;
    private final MemberRequests memberRequests;
    private final UnattendedWork unattendedWork;
    private final McpTools mcpTools;

    public PreferenceTools(PreferenceService preferences, MemberRequests memberRequests, UnattendedWork unattendedWork,
                           McpTools mcpTools) {
        this.preferences = preferences;
        this.memberRequests = memberRequests;
        this.unattendedWork = unattendedWork;
        this.mcpTools = mcpTools;
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        return tokenClass == AgentTokenClass.MAIN ? List.of(listPreferences(), savePreference()) : List.of();
    }

    private SyncToolSpecification listPreferences() {
        return mcpTools.read("list_preferences",
                "How the members like things, with the topics. KEPT: it holds, and it is in your task already. SUGGESTED: it waits "
                        + "for a member, so do not follow it yet. NOT_WANTED: a member turned it down or removed it.",
                Map.of(),
                (household, args) -> preferences.list(household, memberRequests.askingMember(household).orElse(null)));
    }

    private SyncToolSpecification savePreference() {
        return mcpTools.record("save_preference",
                "Remembers how the household or a member likes things, for every later task. The status in the result says "
                        + "what happened. KEPT: it holds from now. SUGGESTED: a member must accept it on Home first. The same "
                        + "topic replaces the old text, so look for its topic with list_preferences when a preference changes.",
                Map.of("topic", string("What it settles, as area.subject, like 'meals.mushrooms' or 'todos.newsletters'."),
                        "text", string("One short sentence that is clear alone, at most 200 characters, like 'No mushrooms in "
                                + "meals.' No links."),
                        "basis", string("Why you think so, at most 200 characters, like 'Emma said so in a chat' or 'You removed "
                                + "4 newsletter todos this month'. The members read it."),
                        "member", string("The name of the member who asks, when it is only about how you deal with them. The "
                                + "others then do not see it. Leave it out when the others need it too, like a food that one "
                                + "member does not eat.")),
                List.of("topic", "text", "basis"),
                (household, args) -> save(household, args.as(PreferenceInput.class)));
    }

    private PreferenceView save(UUID household, PreferenceInput input) {
        if (memberRequests.askingMember(household).isEmpty()) {
            if (!unattendedWork.isReviewRunning(household)) {
                throw new IllegalArgumentException("No member tells you this now. Say it in your summary instead.");
            }
            return preferences.suggest(household, input);
        }
        requireOwn(household, input.member());
        return memberRequests.isSurelyAMembersOwnWord(household) && !unattendedWork.isRunning(household)
                ? preferences.keep(household, input)
                : preferences.suggest(household, input);
    }

    /** One member cannot give Hestia a rule about another that the other alone would see. */
    private void requireOwn(UUID household, String member) {
        if (member != null && !member.isBlank() && !memberRequests.isAsking(household, member)) {
            throw new IllegalArgumentException("member can only be the member who asks. Leave it out for the household.");
        }
    }
}
