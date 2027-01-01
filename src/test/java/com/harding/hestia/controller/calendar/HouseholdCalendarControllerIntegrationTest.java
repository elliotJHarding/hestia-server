package com.harding.hestia.controller.calendar;

import com.google.api.client.googleapis.auth.oauth2.GoogleTokenResponse;
import com.harding.hestia.base.BaseControllerTest;
import com.harding.hestia.entity.chat.ChatTask;
import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.mail.MailProviderKind;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.token.GoogleOauthToken;
import com.harding.hestia.repository.AccessTokenRepository;
import com.harding.hestia.repository.CalendarConnectionRepository;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.service.auth.google.GoogleAuthService;
import com.harding.hestia.service.calendar.CalendarGateway;
import com.harding.hestia.service.calendar.CalendarGateway.CalendarInfo;
import com.harding.hestia.service.chat.ChatService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.ResultActions;

import java.util.List;
import java.util.Map;

import static com.google.api.services.calendar.CalendarScopes.CALENDAR_EVENTS;
import static com.harding.hestia.service.mail.MailConnectionService.GMAIL_READONLY;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.then;
import static org.mockito.Mockito.never;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** A member lets Hestia manage the calendar. Google and the chat with the agent are mocks. */
class HouseholdCalendarControllerIntegrationTest extends BaseControllerTest {

    @MockitoBean
    private GoogleAuthService googleAuthService;
    @MockitoBean
    private CalendarGateway gateway;
    @MockitoBean
    private ChatService chatService;

    @Autowired
    private AccessTokenRepository grants;
    @Autowired
    private CalendarConnectionRepository connections;
    @Autowired
    private MailConnectionRepository mailConnections;

    private AppUser alex;

    @BeforeEach
    void setUp() throws Exception {
        super.baseSetUp();
        alex = createTestUserWithFamily(uniqueEmail("alex"), "Alex", createTestFamilyGroup("Harding"));
        GoogleOauthToken stored = new GoogleOauthToken();
        stored.setId(alex.getEmail());
        grants.save(stored);
        given(gateway.addressOf(any())).willReturn(alex.getEmail());
        given(gateway.calendarsOf(any())).willReturn(List.of(calendar("family", null)));
    }

    @Test
    void afterTheConsentTheAgentLooksAtTheCalendarsByItself() throws Exception {
        connect(CALENDAR_EVENTS, "refresh-token").andExpect(status().isOk()).andExpect(jsonPath("$.managed").value(true));

        then(chatService).should().startTask(any(), eq(ChatTask.CALENDAR_LOOK), eq("calendar"), any(), any(), any());
    }

    @Test
    void aGrantThatWouldCutOffTheInboxIsRefused() throws Exception {
        mailConnections.save(new MailConnection(alex, MailProviderKind.GMAIL, alex.getEmail()));

        connect(CALENDAR_EVENTS, "refresh-token").andExpect(status().isBadRequest());

        then(googleAuthService).should(never()).storeCredential(any(), any());
        connect(CALENDAR_EVENTS + " " + GMAIL_READONLY, "refresh-token").andExpect(status().isOk());
    }

    @Test
    void aGrantThatOnlyReadsTheCalendarIsRefused() throws Exception {
        connect("https://www.googleapis.com/auth/calendar.readonly", "refresh-token").andExpect(status().isBadRequest());

        assertThat(connections.findByMember(alex)).isEmpty();
    }

    @Test
    void theCalendarOfAnotherGoogleAccountIsRefused() throws Exception {
        given(gateway.addressOf(any())).willReturn("someone.else@gmail.com");

        connect(CALENDAR_EVENTS, "refresh-token").andExpect(status().isBadRequest());

        assertThat(connections.findByMember(alex)).isEmpty();
    }

    @Test
    void aMemberSeesEachOfTheirCalendarsInItsGoogleColourAlsoOneThatNobodyExplained() throws Exception {
        given(gateway.calendarsOf(any())).willReturn(List.of(calendar("family", "#d81b60"), calendar("new", "#039be5")));
        mockMvc.perform(authenticatedPut("/calendar/management/calendars", alex)
                .content(toJson(Map.of("id", "family", "purpose", "School and trips", "use", "EVENTS")))).andExpect(status().isNoContent());

        mockMvc.perform(authenticatedGet("/calendar/management", alex))
                .andExpect(jsonPath("$.calendars[0].colour").value("#d81b60"))
                .andExpect(jsonPath("$.calendars[0].purpose").value("School and trips"))
                .andExpect(jsonPath("$.calendars[0].use").value("EVENTS"))
                .andExpect(jsonPath("$.calendars[1].colour").value("#039be5"))
                .andExpect(jsonPath("$.calendars[1].purpose").isEmpty())
                .andExpect(jsonPath("$.calendars[1].use").isEmpty());
    }

    @Test
    void theCalendarsOfAnotherMemberStayTheirs() throws Exception {
        AppUser sam = createTestUserWithFamily(uniqueEmail("sam"), "Sam", alex.getFamilyGroup());

        mockMvc.perform(authenticatedGet("/calendar/management", sam)).andExpect(jsonPath("$.calendars").isEmpty());
    }

    private static CalendarInfo calendar(String id, String colour) {
        return new CalendarInfo(id, id, null, true, true, new CalendarGateway.Look(colour, true));
    }

    private ResultActions connect(String scope, String refreshToken) throws Exception {
        GoogleTokenResponse grant = new GoogleTokenResponse();
        grant.setAccessToken("access-token");
        grant.setScope(scope);
        grant.setRefreshToken(refreshToken);
        given(googleAuthService.exchangeAuthCode(any(), any())).willReturn(grant);
        return mockMvc.perform(authenticatedPost("/calendar/management", alex).content(toJson(Map.of("authCode", "code"))));
    }
}
