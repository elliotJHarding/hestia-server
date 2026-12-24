package com.harding.hestia.controller.mail;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.mail.MailProviderKind;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.repository.MicrosoftTokenRepository;
import com.harding.hestia.service.auth.google.GoogleAuthService;
import com.harding.hestia.service.mail.microsoft.FakeMicrosoft;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/** A member connects and disconnects their own Outlook inbox. Microsoft is a local fake. */
class OutlookControllerIntegrationTest extends BaseControllerTest {

    private static final FakeMicrosoft MICROSOFT = new FakeMicrosoft();

    @DynamicPropertySource
    static void useTheFake(DynamicPropertyRegistry registry) {
        registry.add("oauth.microsoft.client-id", () -> "client");
        registry.add("oauth.microsoft.client-secret", () -> "secret");
        registry.add("oauth.microsoft.redirect-url", () -> "https://hestia.example/api/mail/outlook/callback");
        registry.add("oauth.microsoft.login-url", MICROSOFT::url);
        registry.add("oauth.microsoft.graph-url", MICROSOFT::url);
    }

    @MockitoBean
    private GoogleAuthService googleAuthService;
    @Autowired
    private MailConnectionRepository connections;
    @Autowired
    private MicrosoftTokenRepository tokens;

    private AppUser alex;
    private AppUser sam;

    @AfterAll
    static void stop() {
        MICROSOFT.close();
    }

    @BeforeEach
    void setUp() {
        super.baseSetUp();
        FamilyGroup household = createTestFamilyGroup("Harding");
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", household);
        sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", household);
        MICROSOFT.reset();
        MICROSOFT.givesTokens("access", "refresh")
                .answers("/me/mailFolders/inbox", "{\"id\": \"inbox\"}")
                .answers("/me", "{\"mail\": \"sam@outlook.com\"}");
    }

    @Test
    void aMemberConnectsTheirOutlookInbox() throws Exception {
        String state = stateOf(startConsent(sam, "WEB"));

        connect(sam, state).andExpect(status().isOk())
                .andExpect(jsonPath("$.provider").value("OUTLOOK"))
                .andExpect(jsonPath("$.address").value("sam@outlook.com"));

        assertThat(tokens.findById(sam.getId())).get().extracting("refreshToken").isEqualTo("refresh");
        assertThat(MICROSOFT.requestsTo("/token").getFirst().body()).contains("code=the-code", "code_verifier=");
        mockMvc.perform(authenticatedGet("/mail/connection", sam))
                .andExpect(jsonPath("$.connected").value(true))
                .andExpect(jsonPath("$.outlookOffered").value(true));
    }

    /** Else a person could send their own consent link to another person, and read that person's mail. */
    @Test
    void aConsentThatAnotherMemberStartedIsRefused() throws Exception {
        String state = stateOf(startConsent(alex, "WEB"));

        connect(sam, state).andExpect(status().isBadRequest());

        assertNothingStored(alex);
        assertNothingStored(sam);
        assertThat(MICROSOFT.requestsTo("/token")).isEmpty();
    }

    @Test
    void aConsentWorksOnce() throws Exception {
        String state = stateOf(startConsent(sam, "WEB"));
        connect(sam, state).andExpect(status().isOk());

        connect(sam, state).andExpect(status().isBadRequest());
    }

    @Test
    void theCallbackPassesTheCodeToTheAppThatAskedForIt() throws Exception {
        String state = stateOf(startConsent(sam, "APP"));

        mockMvc.perform(get("/mail/outlook/callback").param("code", "a.b/c&d").param("state", state))
                .andExpect(status().isFound())
                .andExpect(header().string("Location", "grub://outlook?code=a.b%2Fc%26d&state=" + state));
        assertNothingStored(sam);
    }

    @Test
    void theCallbackTellsTheWebAppThatTheMemberDeclined() throws Exception {
        String state = stateOf(startConsent(sam, "WEB"));

        mockMvc.perform(get("/mail/outlook/callback").param("error", "access_denied").param("state", state))
                .andExpect(header().string("Location", "/outlook?state=" + state + "&error=access_denied"));
    }

    @Test
    void anInboxWithNoReadAccessIsNotStored() throws Exception {
        MICROSOFT.reset();
        MICROSOFT.answers("/token", "{\"access_token\": \"a\", \"refresh_token\": \"r\", \"expires_in\": 3600, \"scope\": \"User.Read\"}");

        connect(sam, stateOf(startConsent(sam, "WEB"))).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Microsoft did not give read access to the inbox."));
        assertNothingStored(sam);
    }

    @Test
    void aMemberWithGmailMustDisconnectItFirst() throws Exception {
        connections.save(new MailConnection(sam, MailProviderKind.GMAIL, "sam@gmail.com"));

        postConsent(sam, "WEB").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.detail").value("Disconnect sam@gmail.com before you connect another inbox."));
    }

    @Test
    void disconnectDeletesTheMicrosoftTokensAndKeepsGoogle() throws Exception {
        connect(sam, stateOf(startConsent(sam, "WEB"))).andExpect(status().isOk());

        mockMvc.perform(authenticatedDelete("/mail/connection", sam)).andExpect(status().isNoContent());

        assertNothingStored(sam);
        then(googleAuthService).should(never()).revoke(any());
    }

    private String startConsent(AppUser member, String returnTo) throws Exception {
        JsonNode page = new ObjectMapper().readTree(postConsent(member, returnTo).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString());
        return page.path("url").asText();
    }

    private ResultActions postConsent(AppUser member, String returnTo) throws Exception {
        return mockMvc.perform(authenticatedPost("/mail/outlook/consent", member)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("returnTo", returnTo))));
    }

    private static String stateOf(String consentPage) {
        return UriComponentsBuilder.fromUriString(consentPage).build().getQueryParams().getFirst("state");
    }

    private ResultActions connect(AppUser member, String state) throws Exception {
        return mockMvc.perform(authenticatedPost("/mail/outlook/connection", member)
                .contentType(MediaType.APPLICATION_JSON).content(toJson(Map.of("code", "the-code", "state", state))));
    }

    private void assertNothingStored(AppUser member) {
        assertThat(connections.findByMember(member)).isEmpty();
        assertThat(tokens.findById(member.getId())).isEmpty();
    }
}
