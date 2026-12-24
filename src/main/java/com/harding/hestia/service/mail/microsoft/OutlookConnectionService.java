package com.harding.hestia.service.mail.microsoft;

import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.mail.MailProviderKind;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.service.mail.MailWatchService;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A member connects their own Outlook inbox. The browser goes to Microsoft and comes back to the app, and the app sends
 * the code as the signed-in member. Why not store the code when the browser comes back: anyone could then send their own
 * consent link to another person, and get that person's inbox in their own household.
 */
@Service
public class OutlookConnectionService {

    private static final Duration TIME_TO_CONSENT = Duration.ofMinutes(15);
    private static final Base64.Encoder URL_SAFE = Base64.getUrlEncoder().withoutPadding();

    /** Where the browser goes after Microsoft. Fixed choices, so that the callback cannot send a code elsewhere. */
    public enum ReturnTo {
        WEB("/outlook"),
        APP("grub://outlook"),
        DEV_APP("hestia-dev://outlook");

        private final String url;

        ReturnTo(String url) {
            this.url = url;
        }

        public String url() {
            return url;
        }
    }

    private record PendingConsent(Long memberId, String codeVerifier, ReturnTo returnTo, Instant expiresAt) {
    }

    /** In memory: a restart in these few minutes only means that the member starts again. */
    private final Map<String, PendingConsent> pending = new ConcurrentHashMap<>();
    private final SecureRandom random = new SecureRandom();

    private final MicrosoftAuthService auth;
    private final OutlookMailProvider outlook;
    private final MailConnectionRepository connections;
    private final MailWatchService mailWatch;

    public OutlookConnectionService(MicrosoftAuthService auth, OutlookMailProvider outlook,
                                    MailConnectionRepository connections, MailWatchService mailWatch) {
        this.auth = auth;
        this.outlook = outlook;
        this.connections = connections;
        this.mailWatch = mailWatch;
    }

    /** The Microsoft page where this member gives access. */
    public URI startConsent(AppUser member, ReturnTo returnTo) {
        if (!auth.isConfigured()) {
            throw new IllegalArgumentException("Outlook is not set up on this Hestia server.");
        }
        requireNoOtherInbox(member, null);
        pending.values().removeIf(consent -> consent.expiresAt().isBefore(Instant.now()));
        String state = randomToken();
        String codeVerifier = randomToken();
        pending.put(state, new PendingConsent(member.getId(), codeVerifier, returnTo, Instant.now().plus(TIME_TO_CONSENT)));
        return auth.consentPage(state, sha256(codeVerifier));
    }

    public ReturnTo returnFor(String state) {
        return Optional.ofNullable(state).map(pending::get).map(PendingConsent::returnTo).orElse(ReturnTo.WEB);
    }

    /** Stores the grant that the member just gave. */
    public MailConnection connect(AppUser member, String code, String state) throws IOException {
        PendingConsent consent = take(member, state);
        MicrosoftAuthService.Grant grant = auth.exchange(code, consent.codeVerifier());
        if (!grant.readsMail()) {
            throw new IllegalArgumentException("Microsoft did not give read access to the inbox.");
        }
        if (grant.refreshToken() == null) {
            throw new IllegalArgumentException("Microsoft gave access for one hour only. Connect Outlook again.");
        }
        String address = outlook.addressOf(grant);
        requireNoOtherInbox(member, address);
        auth.store(member, grant);
        mailWatch.accessRestored(member);
        return connections.findByMember(member)
                .orElseGet(() -> connections.save(new MailConnection(member, MailProviderKind.OUTLOOK, address)));
    }

    private PendingConsent take(AppUser member, String state) {
        PendingConsent consent = pending.get(state);
        if (consent == null || !consent.memberId().equals(member.getId()) || consent.expiresAt().isBefore(Instant.now())
                || !pending.remove(state, consent)) {
            throw new IllegalArgumentException("This Microsoft sign-in is not yours, or it ran out. Connect Outlook again.");
        }
        return consent;
    }

    /** A member has one inbox. The same Outlook inbox can connect again, for example after the grant ended. */
    private void requireNoOtherInbox(AppUser member, String address) {
        connections.findByMember(member)
                .filter(connection -> connection.getProvider() != MailProviderKind.OUTLOOK
                        || address != null && !connection.getAddress().equalsIgnoreCase(address))
                .ifPresent(connection -> {
                    throw new IllegalArgumentException("Disconnect %s before you connect another inbox.".formatted(connection.getAddress()));
                });
    }

    private String randomToken() {
        byte[] bytes = new byte[32];
        random.nextBytes(bytes);
        return URL_SAFE.encodeToString(bytes);
    }

    private static String sha256(String value) {
        try {
            return URL_SAFE.encodeToString(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.US_ASCII)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
    }
}
