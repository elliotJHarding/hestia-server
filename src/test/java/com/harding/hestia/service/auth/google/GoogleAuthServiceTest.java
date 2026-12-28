package com.harding.hestia.service.auth.google;

import com.google.api.client.auth.oauth2.TokenResponse;
import com.google.api.client.util.store.MemoryDataStoreFactory;
import com.harding.hestia.properties.GoogleOauthProperties;
import com.harding.hestia.repository.AccessTokenRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Google returns a refresh token only on first consent. These tests pin that a
 * later sign-in without one does not replace the stored grant, which can cover more
 * scopes than the sign-in: the inbox and changes to the calendar.
 */
class GoogleAuthServiceTest {

    private static final String USER = "user@test.local";

    private GoogleAuthService service;

    @BeforeEach
    void setUp() throws Exception {
        PersistedDataStoreFactory dataStoreFactory = mock(PersistedDataStoreFactory.class);
        MemoryDataStoreFactory memory = new MemoryDataStoreFactory();
        when(dataStoreFactory.getDataStore(anyString()))
                .thenAnswer(call -> memory.getDataStore(call.getArgument(0)));

        GoogleOauthProperties properties = new GoogleOauthProperties();
        properties.setGoogleClientId("client-id");
        properties.setGoogleClientSecret("client-secret");
        properties.setRedirectUrl("http://localhost/redirect");

        service = new GoogleAuthService(properties, dataStoreFactory, mock(AccessTokenRepository.class));
    }

    @Test
    void storeCredential_keepsStoredGrant_whenNewResponseHasNoRefreshToken() throws Exception {
        service.storeCredential(tokenResponse("first-access", "first-consent-refresh"), USER);

        service.storeCredential(tokenResponse("second-access", null), USER);

        assertEquals("first-access", service.flow.loadCredential(USER).getAccessToken());
        assertEquals("first-consent-refresh", service.flow.loadCredential(USER).getRefreshToken());
    }

    @Test
    void storeCredential_replacesStoredRefreshToken_whenNewResponseHasOne() throws Exception {
        service.storeCredential(tokenResponse("first-access", "old-refresh"), USER);

        service.storeCredential(tokenResponse("second-access", "new-refresh"), USER);

        assertEquals("new-refresh", service.flow.loadCredential(USER).getRefreshToken());
    }

    @Test
    void storeCredential_storesNothing_whenTheSignInOnlySaysWhoTheMemberIs() throws Exception {
        service.storeCredential(tokenResponse("access", "refresh")
                .setScope("openid https://www.googleapis.com/auth/userinfo.email https://www.googleapis.com/auth/userinfo.profile"), USER);

        assertNull(service.flow.loadCredential(USER));
    }

    private static TokenResponse tokenResponse(String accessToken, String refreshToken) {
        return new TokenResponse()
                .setAccessToken(accessToken)
                .setRefreshToken(refreshToken)
                .setExpiresInSeconds(3599L);
    }
}
