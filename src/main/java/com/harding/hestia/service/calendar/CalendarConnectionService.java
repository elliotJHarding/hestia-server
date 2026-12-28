package com.harding.hestia.service.calendar;

import com.google.api.client.auth.oauth2.TokenResponse;
import com.google.api.services.calendar.CalendarScopes;
import com.harding.hestia.entity.chat.ChatTask;
import com.harding.hestia.entity.mail.MailProviderKind;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.properties.AgentProperties;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.service.auth.google.GoogleAuthService;
import com.harding.hestia.service.agent.HouseholdAgents;
import com.harding.hestia.service.chat.ChatService;
import com.harding.hestia.service.mail.MailConnectionService;
import com.harding.hestia.service.mcp.AgentGuides;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;

/**
 * A member lets Hestia manage their calendar. The agent then looks at the calendars that it does not know yet, and
 * works out what each is for: the member sets nothing up, and corrects it in that chat.
 */
@Service
public class CalendarConnectionService {

    private static final String SHOWN_TEXT = "Look at our calendars and work out what each one is for.";
    private static final String BRIEF = "Calendar task: work out what each of the household's calendars is for. "
            + "Follow the section \"The first look\" of the calendar guide.";

    private final GoogleAuthService googleAuthService;
    private final CalendarGateway gateway;
    private final HouseholdCalendars calendars;
    private final MailConnectionRepository mailConnections;
    private final ChatService chatService;
    private final AgentGuides guides;
    private final HouseholdAgents agents;
    private final AgentProperties properties;

    public CalendarConnectionService(GoogleAuthService googleAuthService, CalendarGateway gateway, HouseholdCalendars calendars,
                                     MailConnectionRepository mailConnections, ChatService chatService,
                                     AgentGuides guides, HouseholdAgents agents,
                                     AgentProperties properties) {
        this.googleAuthService = googleAuthService;
        this.gateway = gateway;
        this.calendars = calendars;
        this.mailConnections = mailConnections;
        this.chatService = chatService;
        this.guides = guides;
        this.agents = agents;
        this.properties = properties;
    }

    /** Stores the member's new Google grant. It replaces the old one, so it must still cover a connected inbox. */
    public void connect(AppUser member, String authCode, String redirectUri) throws IOException {
        TokenResponse grant = googleAuthService.exchangeAuthCode(authCode, redirectUri);
        List<String> scopes = grant.getScope() == null ? List.of() : Arrays.asList(grant.getScope().split(" "));
        if (!scopes.contains(CalendarScopes.CALENDAR_EVENTS)) {
            throw new IllegalArgumentException("Google did not let Hestia manage your calendar.");
        }
        if (hasGmail(member) && !scopes.contains(MailConnectionService.GMAIL_READONLY)) {
            throw new IllegalArgumentException("Google left out the access to your inbox. Connect again, and allow both.");
        }
        if (grant.getRefreshToken() == null) {
            throw new IllegalArgumentException("Google sent no refresh token. Ask for consent again (prompt=consent).");
        }
        String address = gateway.addressOf(grant);
        if (!member.getEmail().equalsIgnoreCase(address)) {
            throw new IllegalArgumentException("Connect the calendar of %s, the account that you sign in with, not %s."
                    .formatted(member.getEmail(), address));
        }
        googleAuthService.storeCredential(grant, member.getEmail());
        calendars.connected(member);
        lookAtNewCalendars(member);
    }

    /** An Outlook inbox does not use the Google grant. */
    private boolean hasGmail(AppUser member) {
        return mailConnections.findByMember(member)
                .filter(connection -> connection.getProvider() == MailProviderKind.GMAIL)
                .isPresent();
    }

    private void lookAtNewCalendars(AppUser member) {
        if (!agents.serves(member)) {
            return;
        }
        boolean allKnown = calendars.find(member.getFamilyGroup().getUuid()).calendars().stream()
                .allMatch(calendar -> calendar.note().isPresent());
        if (!allKnown) {
            chatService.startTask(member, ChatTask.CALENDAR_LOOK, "calendar", SHOWN_TEXT, guides.forTask(BRIEF, "calendar"),
                    Duration.ofSeconds(properties.getMaxDiscoveryWaitSeconds()));
        }
    }
}
