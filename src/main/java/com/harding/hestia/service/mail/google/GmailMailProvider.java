package com.harding.hestia.service.mail.google;

import com.google.api.client.auth.oauth2.TokenResponse;
import com.google.api.client.auth.oauth2.TokenResponseException;
import com.google.api.client.googleapis.json.GoogleJsonResponseException;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.model.History;
import com.google.api.services.gmail.model.HistoryMessageAdded;
import com.google.api.services.gmail.model.ListHistoryResponse;
import com.google.api.services.gmail.model.ListMessagesResponse;
import com.google.api.services.gmail.model.MessagePart;
import com.google.api.services.gmail.model.MessagePartBody;
import com.google.api.services.gmail.model.MessagePartHeader;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.auth.google.GoogleAuthService;
import com.harding.hestia.service.mail.MailAccessLostException;
import com.harding.hestia.service.mail.MailProvider;
import com.harding.hestia.service.mail.MailText;
import com.harding.hestia.service.mail.NoInboxException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

/** Gmail through the member's Google token, with the gmail.readonly scope. */
@Component
public class GmailMailProvider implements MailProvider {

    private static final Logger log = LoggerFactory.getLogger(GmailMailProvider.class);
    private static final int HTTP_NOT_FOUND = 404;
    private static final String ME = "me";
    /** Headers and part names only, so that a search never downloads a body. */
    private static final String HEADER_FIELDS =
            "id,internalDate,payload(headers,filename,parts(filename,parts(filename,parts(filename))))";

    private static final String INBOX = "INBOX";
    /** Gmail puts marketing in these tabs. Hestia does not look at them. */
    private static final Set<String> IGNORED_LABELS = Set.of("CATEGORY_PROMOTIONS", "CATEGORY_SOCIAL", "SPAM", "TRASH", "DRAFT");
    /** A check stops after this many messages, so that it stays below the quota. The next check goes on from there. */
    static final int MAX_NEW_MESSAGES = 100;

    private final GoogleAuthService googleAuthService;
    private final GmailQuota quota;

    public GmailMailProvider(GoogleAuthService googleAuthService, GmailQuota quota) {
        this.googleAuthService = googleAuthService;
        this.quota = quota;
    }

    @Override
    public List<Header> search(AppUser inbox, String query, int max) throws IOException {
        Gmail gmail = googleAuthService.getGmailService(inbox);
        String quotaKey = inbox.getId().toString();
        ListMessagesResponse response = quota.call(quotaKey, GmailQuota.LIST_UNITS, () -> gmail.users().messages()
                .list(ME)
                .setQ(query)
                .setMaxResults((long) max)
                .execute());
        if (response.getMessages() == null) {
            return List.of();
        }
        List<Header> headers = new ArrayList<>();
        for (var listed : response.getMessages()) {
            var message = quota.call(quotaKey, GmailQuota.GET_FULL_UNITS, () -> gmail.users().messages()
                    .get(ME, listed.getId())
                    .setFormat("full")
                    .setFields(HEADER_FIELDS)
                    .execute());
            MessagePart payload = message.getPayload();
            headers.add(new Header(message.getId(), header(payload, "From"), header(payload, "Subject"),
                    instantOf(message.getInternalDate()),
                    parts(payload).map(MessagePart::getFilename).filter(GmailMailProvider::isPresent).toList()));
        }
        return headers;
    }

    @Override
    public Message read(AppUser inbox, String messageId) throws IOException {
        Gmail gmail = googleAuthService.getGmailService(inbox);
        var message = quota.call(inbox.getId().toString(), GmailQuota.GET_FULL_UNITS, () -> gmail.users().messages()
                .get(ME, messageId)
                .setFormat("full")
                .execute());
        MessagePart payload = message.getPayload();
        List<Attachment> attachments = parts(payload)
                .filter(part -> isPresent(part.getFilename()))
                .map(part -> new Attachment(part.getFilename(), part.getMimeType(),
                        part.getBody() == null || part.getBody().getSize() == null ? 0 : part.getBody().getSize()))
                .toList();
        return new Message(message.getId(), header(payload, "From"), header(payload, "To"),
                header(payload, "Subject"), instantOf(message.getInternalDate()), MailText.of(textOf(payload)),
                attachments);
    }

    @Override
    public byte[] download(AppUser inbox, String messageId, String attachmentName) throws IOException {
        Gmail gmail = googleAuthService.getGmailService(inbox);
        var message = quota.call(quotaKey(inbox), GmailQuota.GET_FULL_UNITS, () -> gmail.users().messages()
                .get(ME, messageId)
                .setFormat("full")
                .execute());
        MessagePartBody body = parts(message.getPayload())
                .filter(part -> attachmentName.equals(part.getFilename()) && part.getBody() != null)
                .map(MessagePart::getBody)
                .findFirst()
                .orElseThrow(() -> new FileNotFoundException("Message %s has no attachment with that name".formatted(messageId)));
        if (body.getAttachmentId() == null) {
            return body.decodeData();
        }
        return quota.call(quotaKey(inbox), GmailQuota.GET_ATTACHMENT_UNITS, () -> gmail.users().messages().attachments()
                .get(ME, messageId, body.getAttachmentId())
                .execute()).decodeData();
    }

    /**
     * The address of the inbox that a new, unsaved grant opens.
     *
     * @throws NoInboxException if the Google account has no Gmail, for example an account with an Outlook address
     */
    public String addressOf(TokenResponse grant) throws IOException {
        try {
            return googleAuthService.getGmailService(grant).users().getProfile(ME).execute().getEmailAddress();
        } catch (GoogleJsonResponseException e) {
            if (hasReason(e, "failedPrecondition")) {
                throw new NoInboxException("This Google account has no Gmail inbox.", e);
            }
            throw e;
        }
    }

    @Override
    public String positionOf(AppUser inbox) throws IOException {
        return withAccess(inbox, gmail -> currentPosition(gmail, inbox));
    }

    @Override
    public NewMail newSince(AppUser inbox, String position, Instant lastCheck) throws IOException {
        return withAccess(inbox, gmail -> {
            try {
                return fromHistory(gmail, inbox, position);
            } catch (GoogleJsonResponseException e) {
                if (e.getStatusCode() != HTTP_NOT_FOUND) {
                    throw e;
                }
                log.info("Gmail forgot position {} of member {}. Hestia searches by date instead", position, inbox.getId());
                return fromSearch(gmail, inbox, lastCheck);
            }
        });
    }

    private NewMail fromHistory(Gmail gmail, AppUser inbox, String position) throws IOException {
        Set<String> addedIds = new LinkedHashSet<>();
        String reached = position;
        String page = null;
        do {
            String pageToken = page;
            ListHistoryResponse response = quota.call(quotaKey(inbox), GmailQuota.HISTORY_UNITS, () -> gmail.users().history()
                    .list(ME)
                    .setStartHistoryId(new BigInteger(position))
                    .setHistoryTypes(List.of("messageAdded"))
                    .setPageToken(pageToken)
                    .execute());
            for (History record : Objects.requireNonNullElse(response.getHistory(), List.<History>of())) {
                Objects.requireNonNullElse(record.getMessagesAdded(), List.<HistoryMessageAdded>of())
                        .forEach(added -> addedIds.add(added.getMessage().getId()));
                reached = record.getId().toString();
                if (addedIds.size() >= MAX_NEW_MESSAGES) {
                    return new NewMail(inboxMail(gmail, inbox, addedIds), reached);
                }
            }
            page = response.getNextPageToken();
            if (page == null) {
                reached = response.getHistoryId().toString();
            }
        } while (page != null);
        return new NewMail(inboxMail(gmail, inbox, addedIds), reached);
    }

    /** The position comes first, so that mail that arrives during the search is found again, not missed. */
    private NewMail fromSearch(Gmail gmail, AppUser inbox, Instant lastCheck) throws IOException {
        String position = currentPosition(gmail, inbox);
        ListMessagesResponse response = quota.call(quotaKey(inbox), GmailQuota.LIST_UNITS, () -> gmail.users().messages()
                .list(ME)
                .setQ("in:inbox after:" + lastCheck.getEpochSecond())
                .setMaxResults((long) MAX_NEW_MESSAGES)
                .execute());
        List<String> ids = Objects.requireNonNullElse(response.getMessages(), List.<com.google.api.services.gmail.model.Message>of())
                .stream().map(com.google.api.services.gmail.model.Message::getId).toList();
        return new NewMail(inboxMail(gmail, inbox, ids), position);
    }

    private String currentPosition(Gmail gmail, AppUser inbox) throws IOException {
        return quota.call(quotaKey(inbox), GmailQuota.PROFILE_UNITS, () -> gmail.users().getProfile(ME).execute())
                .getHistoryId().toString();
    }

    /** The headers of the messages that are in the inbox and in no ignored tab. */
    private List<Header> inboxMail(Gmail gmail, AppUser inbox, Collection<String> ids) throws IOException {
        List<Header> headers = new ArrayList<>();
        for (String id : ids) {
            try {
                var message = quota.call(quotaKey(inbox), GmailQuota.GET_METADATA_UNITS, () -> gmail.users().messages()
                        .get(ME, id)
                        .setFormat("metadata")
                        .setMetadataHeaders(List.of("From", "Subject"))
                        .execute());
                if (isInboxMail(message.getLabelIds())) {
                    headers.add(new Header(message.getId(), header(message.getPayload(), "From"),
                            header(message.getPayload(), "Subject"), instantOf(message.getInternalDate()), List.of()));
                }
            } catch (GoogleJsonResponseException e) {
                // The message has gone since, for example a draft that was sent, or mail that the member deleted.
                if (e.getStatusCode() != HTTP_NOT_FOUND) {
                    throw e;
                }
            }
        }
        return headers;
    }

    static boolean isInboxMail(List<String> labels) {
        return labels != null && labels.contains(INBOX) && labels.stream().noneMatch(IGNORED_LABELS::contains);
    }

    @FunctionalInterface
    private interface InboxCall<T> {
        T execute(Gmail gmail) throws IOException;
    }

    /** Tells a grant that has ended apart from a fault that can pass. */
    private <T> T withAccess(AppUser inbox, InboxCall<T> call) throws IOException {
        try {
            return call.execute(googleAuthService.getGmailService(inbox));
        } catch (TokenResponseException e) {
            if (e.getDetails() != null && "invalid_grant".equals(e.getDetails().getError())) {
                throw new MailAccessLostException("the grant has ended", e);
            }
            throw e;
        } catch (GoogleJsonResponseException e) {
            if (isAccessLost(e)) {
                throw new MailAccessLostException("Gmail answered " + e.getStatusCode(), e);
            }
            throw e;
        }
    }

    /** 401: no valid token. 403 insufficientPermissions: a newer grant has no mail scope. */
    private static boolean isAccessLost(GoogleJsonResponseException e) {
        return e.getStatusCode() == 401 || e.getStatusCode() == 403 && hasReason(e, "insufficientPermissions");
    }

    private static boolean hasReason(GoogleJsonResponseException e, String reason) {
        return e.getDetails() != null && e.getDetails().getErrors() != null
                && e.getDetails().getErrors().stream().anyMatch(error -> reason.equals(error.getReason()));
    }

    private static String quotaKey(AppUser inbox) {
        return inbox.getId().toString();
    }

    /** The plain text part if there is one, else the HTML part as text. */
    private static String textOf(MessagePart payload) {
        Optional<String> plain = bodyOf(payload, "text/plain");
        return plain.orElseGet(() -> bodyOf(payload, "text/html").map(MailText::fromHtml).orElse(""));
    }

    private static Optional<String> bodyOf(MessagePart payload, String mimeType) {
        return parts(payload)
                .filter(part -> mimeType.equalsIgnoreCase(part.getMimeType()) && !isPresent(part.getFilename()))
                .filter(part -> part.getBody() != null && part.getBody().getData() != null)
                .map(part -> new String(part.getBody().decodeData(), StandardCharsets.UTF_8))
                .findFirst();
    }

    /** The message part and every part inside it. */
    private static Stream<MessagePart> parts(MessagePart part) {
        if (part == null) {
            return Stream.empty();
        }
        Stream<MessagePart> children = part.getParts() == null ? Stream.empty() : part.getParts().stream();
        return Stream.concat(Stream.of(part), children.flatMap(GmailMailProvider::parts));
    }

    private static String header(MessagePart payload, String name) {
        if (payload == null || payload.getHeaders() == null) {
            return null;
        }
        return payload.getHeaders().stream()
                .filter(header -> name.equalsIgnoreCase(header.getName()))
                .map(MessagePartHeader::getValue)
                .findFirst()
                .orElse(null);
    }

    private static Instant instantOf(Long epochMillis) {
        return epochMillis == null ? null : Instant.ofEpochMilli(epochMillis);
    }

    private static boolean isPresent(String value) {
        return value != null && !value.isBlank();
    }
}
