package com.harding.hestia.service.mcp;

import com.harding.hestia.dto.review.ReviewDtos.BriefLineInput;
import com.harding.hestia.dto.review.ReviewDtos.FollowUpInput;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.service.area.BriefService;
import com.harding.hestia.service.area.FollowUpService;
import io.modelcontextprotocol.server.McpStatelessServerFeatures.SyncToolSpecification;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

import static com.harding.hestia.service.mcp.McpSchemas.*;

/** What Hestia keeps checking for the household, and the morning brief. */
@Component
public class ReviewTools implements McpToolSet {

    private final FollowUpService followUps;
    private final BriefService briefs;
    private final McpTools mcpTools;

    public ReviewTools(FollowUpService followUps, BriefService briefs, McpTools mcpTools) {
        this.followUps = followUps;
        this.briefs = briefs;
        this.mcpTools = mcpTools;
    }

    private record Lines(List<BriefLineInput> lines) {
    }

    @Override
    public List<SyncToolSpecification> tools(AgentTokenClass tokenClass) {
        return tokenClass == AgentTokenClass.MAIN
                ? List.of(listFollowUps(), saveFollowUp(), closeFollowUp(), saveBrief())
                : List.of();
    }

    private SyncToolSpecification listFollowUps() {
        return mcpTools.read("list_follow_ups",
                "What you come back to for the household, to find out or to remind a member of: the open ones by day, then those "
                        + "closed in the last 30 days. ANSWERED: a member told you, and that is a fact. ENDED: a member "
                        + "does not want you to come back to this, so do not add it again.",
                Map.of(),
                (household, args) -> followUps.list(household));
    }

    private SyncToolSpecification saveFollowUp() {
        return mcpTools.record("save_follow_up",
                "Keeps something for a later day: a thing to find out, or a thing that a member asked you to remind them "
                        + "of. You choose the day, and your daily review of that day gets it. For a new one, give "
                        + "topic, question, basis and lookOn. If one with the topic is open, you get that one back and nothing "
                        + "changes. After a look with no result, give its id, the new lookOn, and the basis with what you "
                        + "found. Members see it in the app.",
                Map.of("id", id("The id of an open follow-up that you looked at with no result. Leave it out for a new one."),
                        "member", string("The name of the member who asked for the reminder, or whose own matter it is. The "
                                + "other members then do not see it. Leave it out for the household."),
                        "topic", string("What it settles, as area.subject, like 'insurance.fiat-cover'."),
                        "question", string("One short line: what you must find out, like 'Is the Fiat insured?', or what to "
                                + "say, like 'Remind Emma to pay her mum for the car insurance'."),
                        "basis", string("Why, and what you know until now, at most 2,000 characters. For a reminder: what the "
                                + "member said, how often it comes back, and why you chose the day."),
                        "lookOn", date("The day that you choose: when the answer can be there, or when a reminder helps most.")),
                List.of("lookOn"),
                (household, args) -> followUps.save(household, args.as(FollowUpInput.class)));
    }

    private SyncToolSpecification closeFollowUp() {
        return mcpTools.record("close_follow_up",
                "Closes a follow-up when you found the answer, when you reminded the member, when it does not matter "
                        + "any more, or when you gave it to a member as a question or a todo. First save the fact in its field.",
                Map.of("id", id("The id from list_follow_ups."),
                        "result", string("What you found and where, or what you did with it, at most 2,000 characters."),
                        "nextLookOn", date("For what comes back, like a yearly payment: the next day that you choose. It opens "
                                + "the same follow-up again for that day.")),
                List.of("id", "result"),
                (household, args) -> followUps.close(household, args.uuid("id"), args.string("result"), args.date("nextLookOn", null)));
    }

    private SyncToolSpecification saveBrief() {
        return mcpTools.record("save_brief",
                "Writes the morning brief on Home. Works only in a daily review. A second call replaces the lines. "
                        + "When nothing is worth a line, do not call it: no brief is a good result.",
                Map.of("lines", arrayOf("At most 3 lines, the most important first.",
                        Map.of("subject", string("What it is about, in at most 40 characters, clear alone: 'Home insurance renews'. "
                                        + "No date and no full stop."),
                                "detail", string("The one thing that the member needs to know, in at most 60 characters: '£39 more "
                                        + "than last year, both prices inside'. Leave it out when the subject says enough. No links."),
                                "date", date("The day when the member must act or be somewhere. The app shows it, so do not write "
                                        + "it in the words. Today's date sends a notification, and no other date does. Leave it "
                                        + "out to get the due date of the todo."),
                                "member", string("The name of the one member that the line is for, for example a gift for "
                                        + "another member, or an event that only they see. Leave it out for the household."),
                                "todoId", id("The todo that the line is about, if any. Home then shows the line in place of the todo."),
                                "area", string("The key of the area that the line is about, like 'cars' or 'calendar', if any.")),
                        "subject")),
                List.of("lines"),
                (household, args) -> briefs.save(household, args.as(Lines.class).lines()));
    }
}
