package com.harding.hestia.service.mail;

import com.harding.hestia.entity.mail.MailTriage;
import com.harding.hestia.repository.ChatMessageRepository;
import com.harding.hestia.repository.MailTriageRepository;
import org.springframework.stereotype.Component;

import java.util.Set;
import java.util.UUID;

/**
 * The agent's work with nobody watching. Any sender can start it with an email, so it may do less than a chat.
 * <p>
 * A tool call names the household, not the session. While a member also waits for a chat reply, the call can be
 * the member's, so the limits do not apply.
 */
@Component
public class UnattendedWork {

    /** What gives the household its structure: only a member can ask for a change to it. */
    private static final Set<String> STRUCTURE_CHANGES = Set.of("create_area", "update_area", "set_area_blocks", "save_calendar_note");

    private final MailTriageRepository triages;
    private final ChatMessageRepository messages;

    public UnattendedWork(MailTriageRepository triages, ChatMessageRepository messages) {
        this.triages = triages;
        this.messages = messages;
    }

    public boolean isRunning(UUID householdId) {
        return triages.existsByMember_FamilyGroup_UuidAndStatus(householdId, MailTriage.Status.RUNNING);
    }

    public boolean refuses(UUID householdId, String tool) {
        return STRUCTURE_CHANGES.contains(tool) && isRunning(householdId)
                && messages.findPendingRepliesOfHousehold(householdId).isEmpty();
    }
}
