package com.harding.hestia.controller.mail;

import com.google.api.client.googleapis.auth.oauth2.GoogleTokenResponse;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.agent.AgentTokenClass;
import com.harding.hestia.entity.mail.MailAccess;
import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.mail.MailProviderKind;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.MailAccessRepository;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.service.agent.AgentTokenService;
import com.harding.hestia.service.auth.google.GoogleAuthService;
import com.harding.hestia.service.mail.NoInboxException;
import com.harding.hestia.service.mail.google.GmailMailProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.util.Map;
import java.util.UUID;

import static com.harding.hestia.service.mail.MailConnectionService.GMAIL_READONLY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A member connects their own inbox, disconnects it, and sees the agent's searches and reads. Google is a mock. */
class MailControllerIntegrationTest extends BaseControllerTest {

    private static final String CALENDAR_READONLY = "https://www.googleapis.com/auth/calendar.readonly";

    @MockitoBean
    private GoogleAuthService googleAuthService;
    @MockitoBean
    private GmailMailProvider gmail;

    @Autowired
    private MailConnectionRepository connectionRepository;
    @Autowired
    private MailAccessRepository accessRepository;
    @Autowired
    private AgentTokenService agentTokenService;

    private AppUser alex;
    private AppUser sam;

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        FamilyGroup household = createTestFamilyGroup("Harding");
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", household);
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", household);
    }

    @Test
    void aMemberConnectsTheInboxOfTheAccountTheySignInWith() throws Exception {
        GoogleTokenResponse grant = grant(CALENDAR_READONLY + " " + GMAIL_READONLY, "refresh-token");
        given(googleAuthService.exchangeAuthCode("code", "postmessage")).willReturn(grant);
        given(gmail.addressOf(grant)).willReturn(alex.getEmail().toUpperCase());

        connect(alex)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connected").value(true))
                .andExpect(jsonPath("$.address").value(alex.getEmail().toUpperCase()));

        then(googleAuthService).should().storeCredential(grant, alex.getEmail());
        mockMvc.perform(authenticatedGet("/mail/connection", alex)).andExpect(jsonPath("$.connected").value(true));
        mockMvc.perform(authenticatedGet("/mail/connection", sam)).andExpect(jsonPath("$.connected").value(false));
    }

    @Test
    void aGrantWithoutTheMailScopeIsRefused() throws Exception {
        given(googleAuthService.exchangeAuthCode(any(), any())).willReturn(grant(CALENDAR_READONLY, "refresh-token"));

        connect(alex)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Google did not give read access to the inbox."));
        assertNothingStored();
    }

    @Test
    void aGrantWithoutARefreshTokenIsRefused() throws Exception {
        given(googleAuthService.exchangeAuthCode(any(), any())).willReturn(grant(GMAIL_READONLY, null));

        connect(alex).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(startsWith("Google sent no refresh token.")));
        assertNothingStored();
    }

    @Test
    void theInboxOfAnotherGoogleAccountIsRefused() throws Exception {
        GoogleTokenResponse grant = grant(GMAIL_READONLY, "refresh-token");
        given(googleAuthService.exchangeAuthCode(any(), any())).willReturn(grant);
        given(gmail.addressOf(grant)).willReturn("someone.else@gmail.com");

        connect(alex).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value(containsString("not someone.else@gmail.com")));
        assertNothingStored();
    }

    @Test
    void aGoogleAccountWithNoGmailInboxIsRefusedWithAClearMessage() throws Exception {
        GoogleTokenResponse grant = grant(GMAIL_READONLY, "refresh-token");
        given(googleAuthService.exchangeAuthCode(any(), any())).willReturn(grant);
        given(gmail.addressOf(grant)).willThrow(new NoInboxException("This Google account has no Gmail inbox.", null));

        connect(alex).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("This Google account has no Gmail inbox."));
        assertNothingStored();
    }

    @Test
    void theNativeAppsAuthCodeIsExchangedWithNoRedirectUri() throws Exception {
        given(googleAuthService.exchangeAuthCode(any(), any())).willReturn(grant(CALENDAR_READONLY, null));

        mockMvc.perform(authenticatedPost("/mail/connection", alex)
                .header("X-Client-Type", "mobile")
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("authCode", "code"))));

        then(googleAuthService).should().exchangeAuthCode("code", "");
    }

    @Test
    void aPopupCodeFromTheAppOnTheWebIsExchangedWithThePopupRedirectUri() throws Exception {
        given(googleAuthService.exchangeAuthCode(any(), any())).willReturn(grant(CALENDAR_READONLY, null));

        mockMvc.perform(authenticatedPost("/mail/connection", alex)
                .header("X-Client-Type", "mobile")
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("authCode", "code", "codeFlow", "WEB_POPUP"))));

        then(googleAuthService).should().exchangeAuthCode("code", "postmessage");
    }

    @Test
    void disconnectEndsTheGoogleGrantAndTheConnection() throws Exception {
        connectionRepository.save(new MailConnection(alex, MailProviderKind.GMAIL, alex.getEmail()));

        mockMvc.perform(authenticatedDelete("/mail/connection", alex)).andExpect(status().isNoContent());

        then(googleAuthService).should().revoke(alex);
        assertThat(connectionRepository.findByMember(alex)).isEmpty();
    }

    @Test
    void aMemberSeesTheSearchesAndReadsOfTheirOwnInboxOnly() throws Exception {
        UUID tokenId = agentTokenService.issue(alex, AgentTokenClass.MAIN).token().getId();
        accessRepository.save(MailAccess.search(alex, tokenId, "from:tesco.com", 4));
        accessRepository.save(MailAccess.read(alex, tokenId, "a1", "Your Tesco order"));
        accessRepository.save(MailAccess.read(sam, tokenId, "s1", "Sam's mail"));

        mockMvc.perform(authenticatedGet("/mail/access", alex))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].detail", containsInAnyOrder("from:tesco.com", "Your Tesco order")))
                .andExpect(jsonPath("$[?(@.kind == 'SEARCH')].resultCount", contains(4)));
    }

    private ResultActions connect(AppUser member) throws Exception {
        return mockMvc.perform(authenticatedPost("/mail/connection", member)
                .contentType(MediaType.APPLICATION_JSON)
                .content(toJson(Map.of("authCode", "code"))));
    }

    private void assertNothingStored() throws Exception {
        then(googleAuthService).should(never()).storeCredential(any(), any());
        assertThat(connectionRepository.findByMember(alex)).isEmpty();
    }

    private static GoogleTokenResponse grant(String scope, String refreshToken) {
        GoogleTokenResponse grant = new GoogleTokenResponse();
        grant.setAccessToken("access-token");
        grant.setScope(scope);
        grant.setRefreshToken(refreshToken);
        return grant;
    }
}
