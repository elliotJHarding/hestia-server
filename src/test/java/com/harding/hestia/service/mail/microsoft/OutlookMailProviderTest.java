package com.harding.hestia.service.mail.microsoft;

import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.token.MicrosoftOauthToken;
import com.harding.hestia.properties.MicrosoftOauthProperties;
import com.harding.hestia.repository.MicrosoftTokenRepository;
import com.harding.hestia.service.mail.MailAccessLostException;
import com.harding.hestia.service.mail.MailLimitReachedException;
import com.harding.hestia.service.mail.MailProvider.Attachment;
import com.harding.hestia.service.mail.MailProvider.Header;
import com.harding.hestia.service.mail.MailProvider.Message;
import com.harding.hestia.service.mail.MailProvider.NewMail;
import com.harding.hestia.service.mail.NoInboxException;
import com.harding.hestia.service.mail.microsoft.MicrosoftAuthService.Grant;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/** Reads an Outlook inbox through real HTTP calls to a fake Microsoft. */
class OutlookMailProviderTest {

    private static final String INBOX_MAIL = "/me/mailFolders/inbox/messages";

    private final FakeMicrosoft microsoft = new FakeMicrosoft();
    private final MicrosoftTokenRepository tokens = mock(MicrosoftTokenRepository.class);
    private final AppUser sam = new AppUser();
    private OutlookMailProvider outlook;

    @BeforeEach
    void setUp() {
        sam.setId(7L);
        MicrosoftOauthProperties properties = new MicrosoftOauthProperties();
        properties.setClientId("client");
        properties.setClientSecret("secret");
        properties.setLoginUrl(microsoft.url());
        properties.setGraphUrl(microsoft.url());
        outlook = new OutlookMailProvider(new GraphClient(properties, new MicrosoftAuthService(properties, tokens)));
        tokenExpiresAt(Instant.now().plusSeconds(3000));
    }

    @AfterEach
    void stop() {
        microsoft.close();
    }

    @Test
    void searchGivesTheHeadersWithoutJunkDeletedMailOrDrafts() throws IOException {
        microsoft.answers("/me/messages", messages(
                        message("m1", "archive", "2026-12-20T09:00:00Z", true),
                        message("m2", "junk", "2026-12-19T09:00:00Z", false),
                        message("m3", "bin", "2026-12-18T09:00:00Z", false)))
                .answers("/me/mailFolders/junkemail", "{\"id\": \"junk\"}")
                .answers("/me/mailFolders/deleteditems", "{\"id\": \"bin\"}")
                .answers("/me/messages/m1/attachments", """
                        {"value": [{"id": "a1", "name": "policy.pdf"}, {"id": "a2", "name": "logo.png", "isInline": true}]}""");

        List<Header> found = outlook.search(sam, "subject:\"car policy\" from:aviva", 10);

        assertThat(found).containsExactly(new Header("m1", "Aviva <hello@aviva.com>", "Subject m1",
                Instant.parse("2026-12-20T09:00:00Z"), List.of("policy.pdf")));
        assertThat(microsoft.requestsTo("/me/messages").getFirst().query())
                .contains("$search=\"(subject:\\\"car policy\\\" AND from:aviva)\"")
                .doesNotContain("body");
    }

    @Test
    void readGivesTheTextAndTheAttachments() throws IOException {
        microsoft.answers("/me/messages/m1", """
                        {"id": "m1", "subject": "Your policy", "receivedDateTime": "2026-12-20T09:00:00Z", "hasAttachments": true,
                         "from": {"emailAddress": {"name": "Aviva", "address": "hello@aviva.com"}},
                         "toRecipients": [{"emailAddress": {"name": "sam@outlook.com", "address": "sam@outlook.com"}}],
                         "body": {"contentType": "text", "content": "It renews on 3 January."}}""")
                .answers("/me/messages/m1/attachments", """
                        {"value": [{"id": "a1", "name": "policy.pdf", "contentType": "application/pdf", "size": 1200}]}""");

        assertThat(outlook.read(sam, "m1")).isEqualTo(new Message("m1", "Aviva <hello@aviva.com>", "sam@outlook.com",
                "Your policy", Instant.parse("2026-12-20T09:00:00Z"), "It renews on 3 January.",
                List.of(new Attachment("policy.pdf", "application/pdf", 1200))));
    }

    @Test
    void downloadGivesTheBytesOfTheNamedAttachment() throws IOException {
        microsoft.answers("/me/messages/m1/attachments", "{\"value\": [{\"id\": \"a1\", \"name\": \"policy.pdf\"}]}")
                .answers("/me/messages/m1/attachments/a1/$value", "%PDF");

        assertThat(outlook.download(sam, "m1", "policy.pdf")).asString().isEqualTo("%PDF");
    }

    @Test
    void newMailLooksBackALittleAndGoesOnFromNow() throws IOException {
        microsoft.answers(INBOX_MAIL, messages(message("m1", "inbox", "2026-12-20T09:00:00Z", false)));
        Instant before = Instant.now().minusSeconds(1);

        NewMail newMail = outlook.newSince(sam, "2026-12-20T08:00:00Z", null);

        assertThat(newMail.messages()).extracting(Header::messageId).containsExactly("m1");
        assertThat(Instant.parse(newMail.position())).isAfter(before);
        assertThat(microsoft.requestsTo(INBOX_MAIL).getFirst().query()).contains("receivedDateTime ge 2026-12-20T07:58:00Z");
    }

    @Test
    void aFullPageOfNewMailGoesOnFromItsLastMessage() throws IOException {
        microsoft.answers(INBOX_MAIL, messages(IntStream.range(0, OutlookMailProvider.MAX_NEW_MESSAGES)
                .mapToObj(minute -> message("m" + minute, "inbox", Instant.parse("2026-12-20T09:00:00Z").plusSeconds(60L * minute).toString(), false))
                .toArray(String[]::new)));

        assertThat(outlook.newSince(sam, "2026-12-20T08:00:00Z", null).position()).isEqualTo("2026-12-20T10:39:00Z");
    }

    @Test
    void anExpiredTokenIsRenewedAndTheNewRefreshTokenIsKept() throws IOException {
        tokenExpiresAt(Instant.now());
        microsoft.givesTokens("new-access", "new-refresh").answers("/me/mailFolders/inbox", "{\"id\": \"inbox\"}");

        outlook.positionOf(sam);

        assertThat(microsoft.requestsTo("/token").getFirst().body()).contains("refresh_token=old-refresh");
        assertThat(microsoft.requestsTo("/me/mailFolders/inbox").getFirst().authorization()).isEqualTo("Bearer new-access");
        ArgumentCaptor<MicrosoftOauthToken> saved = ArgumentCaptor.forClass(MicrosoftOauthToken.class);
        verify(tokens).save(saved.capture());
        assertThat(saved.getValue().getRefreshToken()).isEqualTo("new-refresh");
    }

    @Test
    void aGrantThatEndedIsLostAccess() {
        tokenExpiresAt(Instant.now());
        microsoft.answers("/token", 400, "{\"error\": \"invalid_grant\", \"error_description\": \"expired\"}", Map.of());

        assertThatThrownBy(() -> outlook.newSince(sam, "2026-12-20T08:00:00Z", null)).isInstanceOf(MailAccessLostException.class);
    }

    @Test
    void aBriefFaultIsNotLostAccess() {
        microsoft.answers(INBOX_MAIL, 500, "", Map.of());

        assertThatThrownBy(() -> outlook.newSince(sam, "2026-12-20T08:00:00Z", null))
                .isInstanceOf(IOException.class).isNotInstanceOf(MailAccessLostException.class);
    }

    @Test
    void aShortWaitThatOutlookAsksForIsDone() throws IOException {
        microsoft.answers("/me/mailFolders/inbox", 429, "", Map.of("Retry-After", "0"))
                .answers("/me/mailFolders/inbox", "{\"id\": \"inbox\"}");

        outlook.positionOf(sam);

        assertThat(microsoft.requestsTo("/me/mailFolders/inbox")).hasSize(2);
    }

    @Test
    void aLongWaitThatOutlookAsksForIsALimit() {
        microsoft.answers("/me/mailFolders/inbox", 429, "", Map.of("Retry-After", "300"));

        assertThatThrownBy(() -> outlook.positionOf(sam)).isInstanceOf(MailLimitReachedException.class).hasMessageContaining("300 seconds");
    }

    @Test
    void aMicrosoftAccountWithNoInboxIsRefused() {
        microsoft.answers("/me/mailFolders/inbox", 404, "{\"error\": {\"code\": \"MailboxNotEnabledForRESTAPI\"}}", Map.of());

        assertThatThrownBy(() -> outlook.addressOf(new Grant("access", "refresh", Instant.MAX, "Mail.Read")))
                .isInstanceOf(NoInboxException.class).hasMessage("This Microsoft account has no Outlook inbox.");
    }

    private void tokenExpiresAt(Instant expiresAt) {
        given(tokens.findById(7L)).willReturn(Optional.of(new MicrosoftOauthToken(7L, "old-access", "old-refresh", expiresAt)));
    }

    private static String messages(String... messages) {
        return "{\"value\": [" + String.join(",", messages) + "]}";
    }

    private static String message(String id, String folder, String receivedAt, boolean hasAttachments) {
        return """
                {"id": "%s", "subject": "Subject %s", "parentFolderId": "%s", "receivedDateTime": "%s", "hasAttachments": %s,
                 "from": {"emailAddress": {"name": "Aviva", "address": "hello@aviva.com"}}}""".formatted(id, id, folder, receivedAt, hasAttachments);
    }
}
