package com.harding.hestia.service.auth.google;

import com.google.api.client.auth.oauth2.*;
import com.google.api.client.extensions.jetty.auth.oauth2.LocalServerReceiver;
import com.google.api.client.googleapis.auth.oauth2.*;
import com.google.api.client.googleapis.javanet.GoogleNetHttpTransport;
import com.google.api.client.http.javanet.NetHttpTransport;
import com.google.api.client.json.JsonFactory;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.services.calendar.Calendar;
import com.google.api.services.calendar.CalendarScopes;
import com.google.api.services.gmail.Gmail;
import com.google.api.client.http.GenericUrl;
import com.google.api.client.http.HttpResponse;
import com.google.api.client.http.UrlEncodedContent;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.properties.GoogleOauthProperties;
import com.harding.hestia.repository.AccessTokenRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URLDecoder;
import java.security.GeneralSecurityException;
import java.util.List;
import java.util.stream.Stream;
import java.util.Set;
import java.util.Map;

import static java.util.Objects.isNull;
import static java.util.Objects.nonNull;

@Component
public class GoogleAuthService {

    private static final Logger log = LoggerFactory.getLogger(GoogleAuthService.class);
    private static final GenericUrl REVOKE_URL = new GenericUrl("https://oauth2.googleapis.com/revoke");

    private static String APPLICATION_NAME = "Meal Planner";

    private static final List<String> SCOPES = List.of(
            CalendarScopes.CALENDAR_READONLY,
            "https://www.googleapis.com/auth/cloud-platform",
            "https://www.googleapis.com/auth/generative-language.retriever"
    );
    /** What Google lists for a sign-in that asks only for openid, email and profile. */
    private static final Set<String> IDENTITY_SCOPES = Set.of("openid", "email", "profile",
            "https://www.googleapis.com/auth/userinfo.email", "https://www.googleapis.com/auth/userinfo.profile");
    private static final JsonFactory JSON_FACTORY = GsonFactory.getDefaultInstance();
    private final PersistedDataStoreFactory persistedDataStoreFactory;
    private final AccessTokenRepository accessTokenRepository;

    private GoogleClientSecrets clientSecrets;

    GoogleOauthProperties oauthProperties;
    NetHttpTransport httpTransport;
    LocalServerReceiver receiver;

    GoogleAuthorizationCodeFlow flow;

    public GoogleAuthService(GoogleOauthProperties oauthProperties, PersistedDataStoreFactory persistedDataStoreFactory, AccessTokenRepository accessTokenRepository) throws GeneralSecurityException, IOException {
        this.oauthProperties = oauthProperties;
        this.httpTransport = GoogleNetHttpTransport.newTrustedTransport();
        this.receiver = new LocalServerReceiver.Builder()
                .setPort(8080)
                .build();

        clientSecrets = new GoogleClientSecrets();
        GoogleClientSecrets.Details details = new GoogleClientSecrets.Details();
        details.setClientId(oauthProperties.getGoogleClientId());
        details.setClientSecret(oauthProperties.getGoogleClientSecret());
        details.setRedirectUris(List.of(oauthProperties.getRedirectUrl()));
        clientSecrets.setInstalled(details);
        this.persistedDataStoreFactory = persistedDataStoreFactory;

        this.flow = new GoogleAuthorizationCodeFlow.Builder(
                httpTransport, JSON_FACTORY, clientSecrets, SCOPES)
                .setDataStoreFactory(persistedDataStoreFactory)
                .setAccessType("offline")
                .build();
        this.accessTokenRepository = accessTokenRepository;
    }

    public Credential getCredential(AppUser principal) throws IOException {
        Credential credential = flow.loadCredential(principal.getEmail());
        if (nonNull(credential) && credential.getExpiresInSeconds() > 60) {
            return credential;
        }

        if (nonNull(credential) && nonNull(credential.getRefreshToken())) {
            TokenResponse response = refreshAccessToken(principal.getEmail(), credential.getRefreshToken());
            return storeKeepingRefreshToken(response, principal.getEmail());
        }

        return null;
    }

    public String getAuthorizationUrl(AppUser principal) throws IOException {

        GoogleAuthorizationCodeRequestUrl url = flow.newAuthorizationUrl();

        url.setRedirectUri(oauthProperties.getRedirectUrl());

        return url.toString();
    }

    public TokenResponse getAccessToken(String authorizationCode, String userId) throws IOException {
        return getAccessToken(authorizationCode, userId, oauthProperties.getRedirectUrl());
    }

    public TokenResponse getAccessToken(String authorizationCode, String userId, String redirectUri) throws IOException {
        GoogleAuthorizationCodeTokenRequest request =
                flow
                        .newTokenRequest(URLDecoder.decode(authorizationCode))
                        .setRedirectUri(redirectUri)
                        .setClientAuthentication(new ClientParametersAuthentication(oauthProperties.getGoogleClientId(), oauthProperties.getGoogleClientSecret()))
                        .setGrantType("authorization_code");

        return executeTokenRequest(request, userId);
    }

    public void authorize(String authorizationCode, AppUser user) throws IOException {
        TokenResponse response = getAccessToken(authorizationCode, user.getEmail());

        storeCredential(response, user.getEmail());
    }

    public void authorizeMobile(String authorizationCode, AppUser user) throws IOException {
        TokenResponse response = getAccessToken(authorizationCode, user.getEmail(), "");

        storeCredential(response, user.getEmail());
    }

    /**
     * Exchanges an auth-code-flow serverAuthCode for the full Google token
     * response. An auth code is single-use, so the caller exchanges once and
     * reuses the returned response for both identity ({@code getIdToken()}) and
     * the offline credential ({@link #storeCredential}). {@code redirectUri} is
     * "postmessage" for the GIS popup auth-code flow (web) — it must match the
     * value the client obtained the code with.
     */
    public GoogleTokenResponse exchangeAuthCode(String authorizationCode, String redirectUri) throws IOException {
        return flow
                .newTokenRequest(URLDecoder.decode(authorizationCode))
                .setRedirectUri(redirectUri)
                .setClientAuthentication(new ClientParametersAuthentication(oauthProperties.getGoogleClientId(), oauthProperties.getGoogleClientSecret()))
                .setGrantType("authorization_code")
                .execute();
    }

    /**
     * Stores an offline credential from an already-exchanged token response,
     * keyed by user email. Used by the web auth-code login so the single code
     * exchange is not repeated.
     * <p>
     * A sign-in asks only who the member is, so it opens no data and nothing is stored. App versions up to 0.5.0 also
     * ask for the calendar. Such a sign-in brings no refresh token when a grant exists, and the stored grant then
     * stays as it is: the sign-in's access token would cut off the inbox and the calendar until it expires.
     */
    public void storeCredential(TokenResponse response, String userId) throws IOException {
        if (opensNoData(response)) {
            return;
        }
        Credential stored = flow.loadCredential(userId);
        if (isNull(response.getRefreshToken()) && nonNull(stored) && nonNull(stored.getRefreshToken())) {
            return;
        }
        storeKeepingRefreshToken(response, userId);
    }

    private static boolean opensNoData(TokenResponse response) {
        return nonNull(response.getScope())
                && Stream.of(response.getScope().split(" ")).allMatch(IDENTITY_SCOPES::contains);
    }

    /**
     * Google returns a refresh token only on first consent, and
     * createAndStoreCredential stores a fresh credential. Without this, every
     * later login or refresh would overwrite the stored refresh token with null,
     * and AI calls would fail once the access token expires.
     */
    private Credential storeKeepingRefreshToken(TokenResponse response, String userId) throws IOException {
        if (isNull(response.getRefreshToken())) {
            Credential stored = flow.loadCredential(userId);
            if (nonNull(stored)) {
                response.setRefreshToken(stored.getRefreshToken());
            }
        }
        return flow.createAndStoreCredential(response, userId);
    }

    public TokenResponse refreshAccessToken(String userEmail, String refreshToken) throws IOException {
        GoogleRefreshTokenRequest request = new GoogleRefreshTokenRequest(
                httpTransport, flow.getJsonFactory(), refreshToken, oauthProperties.getGoogleClientId(), oauthProperties.getGoogleClientSecret()
        );

        return executeTokenRequest(request, userEmail);
    }

    public Calendar getCalendarService(AppUser principal) throws IOException {
        return new com.google.api.services.calendar.Calendar.Builder(httpTransport, JSON_FACTORY, getCredential(principal))
                .setApplicationName(APPLICATION_NAME)
                .build();
    }

    public Gmail getGmailService(AppUser member) throws IOException {
        return new Gmail.Builder(httpTransport, JSON_FACTORY, getCredential(member))
                .setApplicationName(APPLICATION_NAME)
                .build();
    }

    /** Gmail with a grant that is not stored yet: to see whose inbox it opens before it is stored. */
    public Gmail getGmailService(TokenResponse grant) {
        return new Gmail.Builder(httpTransport, JSON_FACTORY, unstored(grant))
                .setApplicationName(APPLICATION_NAME)
                .build();
    }

    /** Calendar with a grant that is not stored yet: to see whose calendar it opens before it is stored. */
    public Calendar getCalendarService(TokenResponse grant) {
        return new Calendar.Builder(httpTransport, JSON_FACTORY, unstored(grant))
                .setApplicationName(APPLICATION_NAME)
                .build();
    }

    private static Credential unstored(TokenResponse grant) {
        return new Credential(BearerToken.authorizationHeaderAccessMethod()).setAccessToken(grant.getAccessToken());
    }

    /**
     * Ends the member's whole Google grant at Google and deletes the stored token. Google cannot take back
     * one scope only, so the calendar link ends too.
     */
    public void revoke(AppUser member) throws IOException {
        Credential credential = flow.loadCredential(member.getEmail());
        if (nonNull(credential)) {
            String token = nonNull(credential.getRefreshToken()) ? credential.getRefreshToken() : credential.getAccessToken();
            HttpResponse response = httpTransport.createRequestFactory()
                    .buildPostRequest(REVOKE_URL, new UrlEncodedContent(Map.of("token", token)))
                    .setThrowExceptionOnExecuteError(false)
                    .execute();
            if (!response.isSuccessStatusCode()) {
                // 400 means that the grant has already ended, for example in the member's Google account.
                log.warn("Google answered {} to the revoke for member {}", response.getStatusCode(), member.getId());
            }
        }
        accessTokenRepository.deleteById(member.getEmail());
    }

    private TokenResponse executeTokenRequest(TokenRequest request, String userId) throws TokenResponseException {
        try {
            return request.execute();
        } catch (TokenResponseException e) {
            if ("invalid_grant".equals(e.getDetails().getError())) {
                accessTokenRepository.deleteById(userId);
            }
            throw e;
        } catch (IOException e) {
            throw new RuntimeException(e);
        }

    }

}
