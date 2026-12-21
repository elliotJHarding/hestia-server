package com.harding.hestia.service.mail;

import com.google.api.client.auth.oauth2.TokenResponse;
import com.google.api.services.calendar.CalendarScopes;
import com.harding.hestia.entity.mail.MailAccess;
import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.CalendarConnectionRepository;
import com.harding.hestia.repository.MailAccessRepository;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.service.auth.google.GoogleAuthService;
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
    private final MailProvider mailProvider;
    private final MailConnectionRepository connectionRepository;
    private final MailAccessRepository accessRepository;
    private final MailWatchService mailWatch;
    private final CalendarConnectionRepository calendarConnections;

    public MailConnectionService(GoogleAuthService googleAuthService, MailProvider mailProvider,
                                 MailConnectionRepository connectionRepository, MailAccessRepository accessRepository,
                                 MailWatchService mailWatch, CalendarConnectionRepository calendarConnections) {
        this.googleAuthService = googleAuthService;
        this.mailProvider = mailProvider;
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
        TokenResponse grant = googleAuthService.exchangeAuthCode(authCode, redirectUri);
        if (!scopesOf(grant).contains(GMAIL_READONLY)) {
            throw new IllegalArgumentException("Google did not give read access to the inbox.");
        }
        if (grant.getRefreshToken() == null) {
            // Without it, the stored refresh token from an earlier consent stays, and it has no mail scope.
            throw new IllegalArgumentException("Google sent no refresh token. Ask for consent again (prompt=consent).");
        }
        String address = mailProvider.addressOf(grant);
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
                .orElseGet(() -> connectionRepository.save(new MailConnection(member, address)));
    }

    /** Ends the Google grant, so the server can no longer read the inbox. The calendar link ends too. */
    public void disconnect(AppUser member) throws IOException {
        googleAuthService.revoke(member);
        connectionRepository.findByMember(member).ifPresent(connectionRepository::delete);
        mailWatch.forget(member);
        calendarConnections.deleteByMember(member);
    }

    /** The newest 200 searches and reads of the member's inbox. */
    public List<MailAccess> accessLogOf(AppUser member) {
        return accessRepository.findTop200ByInboxOrderByAccessedAtDesc(member);
    }

    private static List<String> scopesOf(TokenResponse grant) {
        return grant.getScope() == null ? List.of() : Arrays.asList(grant.getScope().split(" "));
    }
}
