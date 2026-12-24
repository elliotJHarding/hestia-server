package com.harding.hestia.service.mail.google;

import com.google.api.client.auth.oauth2.TokenResponse;
import com.google.api.client.http.LowLevelHttpRequest;
import com.google.api.client.http.LowLevelHttpResponse;
import com.google.api.client.json.gson.GsonFactory;
import com.google.api.client.testing.http.MockHttpTransport;
import com.google.api.client.testing.http.MockLowLevelHttpRequest;
import com.google.api.client.testing.http.MockLowLevelHttpResponse;
import com.google.api.services.gmail.Gmail;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.auth.google.GoogleAuthService;
import com.harding.hestia.service.mail.MailAccessLostException;
import com.harding.hestia.service.mail.MailProvider.Header;
import com.harding.hestia.service.mail.MailProvider.NewMail;
import com.harding.hestia.service.mail.NoInboxException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

/** Finds new mail and downloads attachments through the real Gmail client, with Gmail's HTTP answers faked. */
class GmailMailProviderTest {

    private static final Instant LAST_CHECK = Instant.ofEpochSecond(1_797_800_000);

    /** The answer to the first path that the request URL contains. */
    private final Map<String, Answer> answers = new LinkedHashMap<>();
    private final List<String> requests = new ArrayList<>();
    private final AppUser alex = new AppUser();
    private final GoogleAuthService google = mock(GoogleAuthService.class);
    private GmailMailProvider provider;

    private record Answer(int status, String body) {
    }

    @BeforeEach
    void setUp() throws IOException {
        alex.setId(7L);
        given(google.getGmailService(any(AppUser.class))).willReturn(gmailClient());
        provider = new GmailMailProvider(google, new GmailQuota(1_000_000, 1));
    }

    @Test
    void aGoogleAccountWithNoGmailIsRefused() {
        TokenResponse grant = new TokenResponse();
        given(google.getGmailService(grant)).willReturn(gmailClient());
        answers.put("/profile", new Answer(400, """
                {"error": {"code": 400, "message": "Mail service not enabled",
                 "errors": [{"domain": "global", "reason": "failedPrecondition", "message": "Mail service not enabled"}]}}"""));

        assertThatThrownBy(() -> provider.addressOf(grant))
                .isInstanceOf(NoInboxException.class).hasMessage("This Google account has no Gmail inbox.");
    }

    @Test
    void givesTheInboxMailAddedAfterThePositionWithoutMarketing() throws IOException {
        history("120", record("110", "aviva"), record("111", "offer"), record("112", "friend"), record("113", "sent"));
        message("aviva", "Your renewal", "INBOX", "CATEGORY_UPDATES");
        message("offer", "50% off", "INBOX", "CATEGORY_PROMOTIONS");
        message("friend", "New follower", "INBOX", "CATEGORY_SOCIAL");
        message("sent", "Re: hello", "SENT");

        NewMail newMail = provider.newSince(alex, "100", LAST_CHECK);

        assertThat(newMail.messages()).extracting(Header::messageId, Header::subject)
                .containsExactly(org.assertj.core.groups.Tuple.tuple("aviva", "Your renewal"));
        assertThat(newMail.position()).isEqualTo("120");
        assertThat(requests.getFirst()).contains("startHistoryId=100").contains("historyTypes=messageAdded");
    }

    @Test
    void movesThePositionWhenNothingIsNew() throws IOException {
        history("120");

        assertThat(provider.newSince(alex, "100", LAST_CHECK)).isEqualTo(new NewMail(List.of(), "120"));
    }

    @Test
    void leavesOutAMessageThatWasDeletedSince() throws IOException {
        history("120", record("110", "gone"), record("111", "aviva"));
        message("aviva", "Your renewal", "INBOX");

        assertThat(provider.newSince(alex, "100", LAST_CHECK).messages()).extracting(Header::messageId)
                .containsExactly("aviva");
    }

    @Test
    void stopsAfterTheMostMessagesForOneCheckAndGoesOnFromThere() throws IOException {
        int tooMany = GmailMailProvider.MAX_NEW_MESSAGES + 20;
        history("999", IntStream.range(0, tooMany).mapToObj(i -> record(String.valueOf(200 + i), "m" + i)).toArray(String[]::new));

        NewMail newMail = provider.newSince(alex, "100", LAST_CHECK);

        assertThat(newMail.position()).isEqualTo(String.valueOf(200 + GmailMailProvider.MAX_NEW_MESSAGES - 1));
        assertThat(requests).filteredOn(url -> url.contains("/messages/")).hasSize(GmailMailProvider.MAX_NEW_MESSAGES);
    }

    @Test
    void searchesByDateWhenGmailForgotThePosition() throws IOException {
        answers.put("/history", new Answer(404, error(404, "notFound")));
        answers.put("/profile", new Answer(200, "{\"historyId\": \"500\"}"));
        message("aviva", "Your renewal", "INBOX");
        answers.put("/messages?", new Answer(200, "{\"messages\": [{\"id\": \"aviva\"}]}"));

        NewMail newMail = provider.newSince(alex, "100", LAST_CHECK);

        assertThat(newMail.messages()).extracting(Header::messageId).containsExactly("aviva");
        assertThat(newMail.position()).isEqualTo("500");
        assertThat(requests).anyMatch(url -> url.contains("after:" + LAST_CHECK.getEpochSecond()));
    }

    @Test
    void saysThatAccessIsLostWhenGmailRefusesTheGrant() {
        answers.put("/history", new Answer(401, error(401, "authError")));

        assertThatThrownBy(() -> provider.newSince(alex, "100", LAST_CHECK)).isInstanceOf(MailAccessLostException.class);
    }

    @Test
    void aFaultAtGmailIsNotLostAccess() {
        answers.put("/history", new Answer(400, error(400, "failedPrecondition")));

        assertThatThrownBy(() -> provider.newSince(alex, "100", LAST_CHECK))
                .isInstanceOf(IOException.class).isNotInstanceOf(MailAccessLostException.class);
    }

    @Test
    void downloadsAnAttachmentInsideANestedPart() throws IOException {
        answers.put("/attachments/att-2", new Answer(200, "{\"data\": \"%s\"}".formatted(base64Url("schedule bytes"))));
        messageWithAttachments();

        assertThat(provider.download(alex, "aviva", "schedule.pdf")).asString().isEqualTo("schedule bytes");
    }

    @Test
    void takesASmallAttachmentFromTheMessageItself() throws IOException {
        messageWithAttachments();

        assertThat(provider.download(alex, "aviva", "note.pdf")).asString().isEqualTo("note bytes");
        assertThat(requests).noneMatch(url -> url.contains("/attachments/"));
    }

    private void messageWithAttachments() {
        answers.put("/messages/aviva", new Answer(200, """
                {"id": "aviva", "payload": {"filename": "", "parts": [
                  {"filename": "note.pdf", "body": {"data": "%s"}},
                  {"filename": "", "parts": [{"filename": "schedule.pdf", "body": {"attachmentId": "att-2", "size": 14}}]}]}}"""
                .formatted(base64Url("note bytes"))));
    }

    private static String base64Url(String text) {
        return Base64.getUrlEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8));
    }

    private void history(String newestPosition, String... records) {
        answers.put("/history", new Answer(200, "{\"historyId\": \"%s\", \"history\": [%s]}"
                .formatted(newestPosition, String.join(",", records))));
    }

    private static String record(String id, String messageId) {
        return "{\"id\": \"%s\", \"messagesAdded\": [{\"message\": {\"id\": \"%s\"}}]}".formatted(id, messageId);
    }

    private void message(String id, String subject, String... labels) {
        answers.put("/messages/" + id, new Answer(200, """
                {"id": "%s", "internalDate": "1797800100000", "labelIds": [%s],
                 "payload": {"headers": [{"name": "Subject", "value": "%s"}]}}"""
                .formatted(id, List.of(labels).stream().map("\"%s\""::formatted).collect(Collectors.joining(",")), subject)));
    }

    private static String error(int code, String reason) {
        return "{\"error\": {\"code\": %d, \"errors\": [{\"reason\": \"%s\"}]}}".formatted(code, reason);
    }

    /** A message that a test does not name does not exist. */
    private MockHttpTransport gmail() {
        return new MockHttpTransport() {
            @Override
            public LowLevelHttpRequest buildRequest(String method, String url) {
                requests.add(url);
                Answer answer = answers.entrySet().stream().filter(entry -> url.contains(entry.getKey()))
                        .map(Map.Entry::getValue).findFirst().orElse(new Answer(404, error(404, "notFound")));
                return new MockLowLevelHttpRequest() {
                    @Override
                    public LowLevelHttpResponse execute() {
                        return new MockLowLevelHttpResponse().setStatusCode(answer.status())
                                .setContentType("application/json").setContent(answer.body());
                    }
                };
            }
        };
    }

    private Gmail gmailClient() {
        return new Gmail.Builder(gmail(), GsonFactory.getDefaultInstance(), null).setApplicationName("test").build();
    }
}
