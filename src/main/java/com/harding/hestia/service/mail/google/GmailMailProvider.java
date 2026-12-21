package com.harding.hestia.service.mail.google;

import com.google.api.client.auth.oauth2.TokenResponse;
import com.google.api.services.gmail.Gmail;
import com.google.api.services.gmail.model.ListMessagesResponse;
import com.google.api.services.gmail.model.MessagePart;
import com.google.api.services.gmail.model.MessagePartHeader;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.auth.google.GoogleAuthService;
import com.harding.hestia.service.mail.MailProvider;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/** Gmail through the member's Google token, with the gmail.readonly scope. */
@Component
public class GmailMailProvider implements MailProvider {

    private static final String ME = "me";
    /** Headers and part names only, so that a search never downloads a body. */
    private static final String HEADER_FIELDS =
            "id,internalDate,payload(headers,filename,parts(filename,parts(filename,parts(filename))))";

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
    public String addressOf(TokenResponse grant) throws IOException {
        return googleAuthService.getGmailService(grant).users().getProfile(ME).execute().getEmailAddress();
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
