package com.harding.hestia.service.mail.microsoft;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.token.MicrosoftOauthToken;
import com.harding.hestia.properties.MicrosoftOauthProperties;
import com.harding.hestia.repository.MicrosoftTokenRepository;
import com.harding.hestia.service.mail.MailAccessLostException;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/** Microsoft sign-in for personal accounts: the consent page, and the tokens that read a member's inbox. */
@Component
public class MicrosoftAuthService {

    private static final String MAIL_READ = "Mail.Read";
    /** offline_access gives the refresh token. User.Read gives the address of the account. */
    private static final String SCOPES = "offline_access User.Read " + MAIL_READ;
    private static final Duration EXPIRY_MARGIN = Duration.ofMinutes(1);
    /** The member ended the grant, or it expired. Only a new consent helps. */
    private static final Set<String> GRANT_ENDED = Set.of("invalid_grant", "interaction_required", "consent_required");

    /** A new grant that is not stored yet. */
    public record Grant(String accessToken, String refreshToken, Instant expiresAt, String scope) {

        boolean readsMail() {
            return scope != null && Arrays.stream(scope.split(" "))
                    .anyMatch(granted -> granted.equalsIgnoreCase(MAIL_READ) || granted.endsWith("/" + MAIL_READ));
        }
    }

    private final MicrosoftOauthProperties properties;
    private final MicrosoftTokenRepository tokens;

    public MicrosoftAuthService(MicrosoftOauthProperties properties, MicrosoftTokenRepository tokens) {
        this.properties = properties;
        this.tokens = tokens;
    }

    public boolean isConfigured() {
        return properties.isConfigured();
    }

    /** The page where the member picks an account and allows Hestia to read its mail. */
    public URI consentPage(String state, String codeChallenge) {
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("client_id", properties.getClientId());
        parameters.put("response_type", "code");
        parameters.put("redirect_uri", properties.getRedirectUrl());
        parameters.put("response_mode", "query");
        parameters.put("scope", SCOPES);
        parameters.put("state", state);
        parameters.put("code_challenge", codeChallenge);
        parameters.put("code_challenge_method", "S256");
        // Without it, Microsoft takes the account that the browser is signed in with, and the member cannot choose.
        parameters.put("prompt", "select_account");
        return URI.create(properties.getLoginUrl() + "/authorize?" + MicrosoftHttp.encoded(parameters));
    }

    public Grant exchange(String code, String codeVerifier) throws IOException {
        try {
            return requestGrant(Map.of(
                    "grant_type", "authorization_code",
                    "code", code,
                    "redirect_uri", properties.getRedirectUrl(),
                    "code_verifier", codeVerifier));
        } catch (MailAccessLostException e) {
            throw new IllegalArgumentException("The Microsoft sign-in ran out. Connect Outlook again.", e);
        }
    }

    public void store(AppUser member, Grant grant) {
        tokens.save(new MicrosoftOauthToken(member.getId(), grant.accessToken(), grant.refreshToken(), grant.expiresAt()));
    }

    /**
     * Deletes the tokens. Microsoft has no call to end the grant of a personal account: the member can remove Hestia
     * on their Microsoft account page.
     */
    public void forget(AppUser member) {
        tokens.deleteById(member.getId());
    }

    /** A token that is valid now. */
    String accessToken(AppUser member) throws IOException {
        MicrosoftOauthToken stored = storedToken(member);
        return stored.getExpiresAt().isAfter(Instant.now().plus(EXPIRY_MARGIN)) ? stored.getAccessToken() : refresh(member, stored);
    }

    /** A new token, for when Microsoft refused one that looked valid. */
    String refreshedAccessToken(AppUser member) throws IOException {
        return refresh(member, storedToken(member));
    }

    private MicrosoftOauthToken storedToken(AppUser member) throws MailAccessLostException {
        return tokens.findById(member.getId())
                .orElseThrow(() -> new MailAccessLostException("no Microsoft token is stored", null));
    }

    private String refresh(AppUser member, MicrosoftOauthToken stored) throws IOException {
        Grant grant = requestGrant(Map.of("grant_type", "refresh_token", "refresh_token", stored.getRefreshToken()));
        // Microsoft gives a new refresh token with each refresh, and each one lives for a limited time.
        String refreshToken = grant.refreshToken() == null ? stored.getRefreshToken() : grant.refreshToken();
        store(member, new Grant(grant.accessToken(), refreshToken, grant.expiresAt(), grant.scope()));
        return grant.accessToken();
    }

    private Grant requestGrant(Map<String, String> parameters) throws IOException {
        Map<String, String> form = new LinkedHashMap<>(parameters);
        form.put("client_id", properties.getClientId());
        form.put("client_secret", properties.getClientSecret());
        form.put("scope", SCOPES);
        HttpResponse<byte[]> response = MicrosoftHttp.send(HttpRequest.newBuilder(URI.create(properties.getLoginUrl() + "/token"))
                .timeout(MicrosoftHttp.TIMEOUT)
                .header("Content-Type", "application/x-www-form-urlencoded")
                .POST(HttpRequest.BodyPublishers.ofString(MicrosoftHttp.encoded(form)))
                .build());
        JsonNode body = MicrosoftHttp.json(response);
        if (response.statusCode() != 200) {
            String error = body.path("error").asText();
            String message = "Microsoft answered %d %s: %s".formatted(response.statusCode(), error,
                    body.path("error_description").asText());
            throw GRANT_ENDED.contains(error) ? new MailAccessLostException(message, null) : new IOException(message);
        }
        return new Grant(body.path("access_token").asText(), body.path("refresh_token").asText(null),
                Instant.now().plusSeconds(body.path("expires_in").asLong()), body.path("scope").asText(null));
    }
}
