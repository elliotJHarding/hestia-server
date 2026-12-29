package com.harding.hestia.service.agent;

import com.harding.hestia.entity.agent.UnattendedRun.Status;
import com.harding.hestia.entity.preference.Preference;
import com.harding.hestia.entity.review.DailyReview;
import com.harding.hestia.repository.CalendarNoteRepository;
import com.harding.hestia.repository.ChatMessageRepository;
import com.harding.hestia.repository.DailyReviewRepository;
import com.harding.hestia.repository.MailTriageRepository;
import com.harding.hestia.repository.PreferenceRepository;
import com.harding.hestia.repository.QuestionRepository;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * The agent's work with nobody watching: a mail triage, which any sender can start with an email, and the daily
 * review, which only the server starts. Each may do less than a chat, and a triage the least.
 * <p>
 * A tool call names the household, not the session. While a member also waits for a chat reply, the call can be
 * the member's, so the limits do not apply.
 */
@Component
public class UnattendedWork {

    private static final String SAY_IT_INSTEAD = "No member is here to ask for this. Say it in your summary instead.";

    /** A change to the household's structure. */
    private static final Set<String> MEMBER_STARTED = Set.of("create_area", "update_area", "set_area_blocks");
    /**
     * An answer to a question becomes a fact, so an email must not choose what Hestia asks. Nor must an email write
     * on a member's own todo.
     */
    private static final Set<String> NOT_IN_A_TRIAGE = Set.of("save_calendar_note", "ask_member", "prepare_todo",
            "save_preference");

    private final MailTriageRepository triages;
    private final DailyReviewRepository reviews;
    private final ChatMessageRepository messages;
    private final QuestionRepository questions;
    private final CalendarNoteRepository calendarNotes;
    private final PreferenceRepository preferences;

    public UnattendedWork(MailTriageRepository triages, DailyReviewRepository reviews, ChatMessageRepository messages,
                          QuestionRepository questions, CalendarNoteRepository calendarNotes,
                          PreferenceRepository preferences) {
        this.triages = triages;
        this.reviews = reviews;
        this.messages = messages;
        this.questions = questions;
        this.calendarNotes = calendarNotes;
        this.preferences = preferences;
    }

    public boolean isRunning(UUID householdId) {
        return isTriageRunning(householdId) || runningReview(householdId).isPresent();
    }

    public boolean isReviewRunning(UUID householdId) {
        return runningReview(householdId).isPresent();
    }

    /** One agent run at a time in a household: each run starts a container on the agent's small server. */
    public boolean isAgentBusy(UUID householdId) {
        return isRunning(householdId) || doesAMemberWait(householdId);
    }

    /** Why the unattended work that runs now may not make this tool call. Empty when it may. */
    public Optional<String> refusal(UUID householdId, String tool, Map<String, Object> arguments) {
        boolean structure = MEMBER_STARTED.contains(tool);
        if (!structure && !NOT_IN_A_TRIAGE.contains(tool) || doesAMemberWait(householdId)) {
            return Optional.empty();
        }
        if (isTriageRunning(householdId)) {
            return Optional.of(SAY_IT_INSTEAD);
        }
        return runningReview(householdId).flatMap(review -> structure ? Optional.of(SAY_IT_INSTEAD)
                : refusalInReview(review, tool, arguments));
    }

    private Optional<String> refusalInReview(DailyReview review, String tool, Map<String, Object> arguments) {
        return switch (tool) {
            case "ask_member" -> questions.countByHouseholdAndAskedAtAfter(review.getHousehold(), review.getStartedAt()) > 0
                    ? Optional.of("A review asks one question at most, and you asked one. Work from your guess.")
                    : Optional.empty();
            case "save_calendar_note" -> calendarNotes.findByHousehold_UuidAndCalendarId(review.getHousehold().getUuid(),
                            String.valueOf(arguments.get("calendarId")))
                    .map(note -> "This calendar has a purpose already. Only a member can change it, in a chat.");
            case "save_preference" -> preferences.existsByHouseholdAndStatusAndCreatedAtAfter(review.getHousehold(),
                    Preference.Status.SUGGESTED, review.getStartedAt())
                    ? Optional.of("A review suggests one preference at most, and you suggested one.")
                    : Optional.empty();
            default -> Optional.empty();
        };
    }

    private boolean isTriageRunning(UUID householdId) {
        return triages.existsByMember_FamilyGroup_UuidAndStatus(householdId, Status.RUNNING);
    }

    private Optional<DailyReview> runningReview(UUID householdId) {
        return reviews.findFirstByHousehold_UuidAndStatus(householdId, Status.RUNNING);
    }

    private boolean doesAMemberWait(UUID householdId) {
        return !messages.findPendingRepliesOfHousehold(householdId).isEmpty();
    }
}
