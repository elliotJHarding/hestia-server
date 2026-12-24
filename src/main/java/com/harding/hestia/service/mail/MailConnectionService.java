package com.harding.hestia.service.mail;

import com.google.api.client.auth.oauth2.TokenResponse;
import com.google.api.services.calendar.CalendarScopes;
import com.harding.hestia.entity.mail.MailAccess;
import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.mail.MailProviderKind;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.CalendarConnectionRepository;
import com.harding.hestia.repository.MailAccessRepository;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.service.auth.google.GoogleAuthService;
import com.harding.hestia.service.mail.google.GmailMailProvider;
import com.harding.hestia.service.mail.microsoft.MicrosoftAuthService;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;

/** A member connects and disconnects their own inbox, and sees what the agent did in it. */
@Service
public class MailConnectionService {

    public static final String GMAIL_READONLY = "https://www.googleapis.com/auth/gmail.readonly";

    private final GoogleAuthService googleAuthService;
    private final GmailMailProvider gmail;
    private final MicrosoftAuthService microsoftAuth;
    private final MailConnectionRepository connectionRepository;
    private final MailAccessRepository accessRepository;
    private final MailWatchService mailWatch;
    private final CalendarConnectionRepository calendarConnections;

    public MailConnectionService(GoogleAuthService googleAuthService, GmailMailProvider gmail, MicrosoftAuthService microsoftAuth,
                                 MailConnectionRepository connectionRepository, MailAccessRepository accessRepository,
                                 MailWatchService mailWatch, CalendarConnectionRepository calendarConnections) {
        this.googleAuthService = googleAuthService;
        this.gmail = gmail;
        this.microsoftAuth = microsoftAuth;
        this.connectionRepository = connectionRepository;
        this.accessRepository = accessRepository;
        this.mailWatch = mailWatch;
        this.calendarConnections = calendarConnections;
    }

    public Optional<MailConnection> connectionOf(AppUser member) {
        return connectionRepository.findByMember(member);
    }

    /**
     * Stores the member's new Google grant, which must include gmail.readonly and a refresh token,
     * and must open the inbox of the account that the member signs in with.
     */
    public MailConnection connect(AppUser member, String authCode, String redirectUri) throws IOException {
        requireNoOutlook(member);
        TokenResponse grant = googleAuthService.exchangeAuthCode(authCode, redirectUri);
        if (!scopesOf(grant).contains(GMAIL_READONLY)) {
            throw new IllegalArgumentException("Google did not give read access to the inbox.");
        }
        if (grant.getRefreshToken() == null) {
            // Without it, the stored refresh token from an earlier consent stays, and it has no mail scope.
            throw new IllegalArgumentException("Google sent no refresh token. Ask for consent again (prompt=consent).");
        }
        String address = addressOf(grant);
        if (!member.getEmail().equalsIgnoreCase(address)) {
            throw new IllegalArgumentException("Connect the inbox of %s, the account that you sign in with, not %s."
                    .formatted(member.getEmail(), address));
        }
        googleAuthService.storeCredential(grant, member.getEmail());
        if (!scopesOf(grant).contains(CalendarScopes.CALENDAR_EVENTS)) {
            // The new grant replaces the old one, so Hestia can no longer change events for this member.
            calendarConnections.deleteByMember(member);
        }
        mailWatch.accessRestored(member);
        return connectionRepository.findByMember(member)
                .orElseGet(() -> connectionRepository.save(new MailConnection(member, MailProviderKind.GMAIL, address)));
    }

    /** The server can no longer read the inbox. For Gmail, the whole Google grant ends, and so does the calendar link. */
    public void disconnect(AppUser member) throws IOException {
        if (hasOutlook(member)) {
            microsoftAuth.forget(member);
        } else {
            googleAuthService.revoke(member);
            calendarConnections.deleteByMember(member);
        }
        connectionRepository.findByMember(member).ifPresent(connectionRepository::delete);
        mailWatch.forget(member);
    }

    private void requireNoOutlook(AppUser member) {
        if (hasOutlook(member)) {
            throw new IllegalArgumentException("Disconnect Outlook before you connect Gmail.");
        }
    }

    private boolean hasOutlook(AppUser member) {
        return connectionRepository.findByMember(member)
                .filter(connection -> connection.getProvider() == MailProviderKind.OUTLOOK)
                .isPresent();
    }

    private String addressOf(TokenResponse grant) throws IOException {
        try {
            return gmail.addressOf(grant);
        } catch (NoInboxException e) {
            if (microsoftAuth.isConfigured()) {
                throw new NoInboxException(e.getMessage() + " If your mail is in Outlook, connect Outlook instead.", e);
            }
            throw e;
        }
    }

    /** The newest 200 searches and reads of the member's inbox. */
    public List<MailAccess> accessLogOf(AppUser member) {
        return accessRepository.findTop200ByInboxOrderByAccessedAtDesc(member);
    }

    private static List<String> scopesOf(TokenResponse grant) {
        return grant.getScope() == null ? List.of() : Arrays.asList(grant.getScope().split(" "));
    }
}
