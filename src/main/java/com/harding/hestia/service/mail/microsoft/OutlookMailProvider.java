package com.harding.hestia.service.mail.microsoft;

import com.fasterxml.jackson.databind.JsonNode;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.service.mail.MailProvider;
import com.harding.hestia.service.mail.MailText;
import com.harding.hestia.service.mail.NoInboxException;
import org.springframework.stereotype.Component;

import java.io.FileNotFoundException;
import java.io.IOException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import java.util.stream.StreamSupport;

/** A personal Outlook.com inbox through Microsoft Graph, with the Mail.Read permission. */
@Component
public class OutlookMailProvider implements MailProvider {

    /** Never the body, so that a search does not download one. */
    private static final String HEADER_FIELDS = "id,subject,from,receivedDateTime,hasAttachments,isDraft,parentFolderId";
    private static final List<String> IGNORED_FOLDERS = List.of("junkemail", "deleteditems");
    /** A check stops after this many messages. The next check goes on from there. */
    static final int MAX_NEW_MESSAGES = 100;
    /** Two messages can appear in another order than their times, so each check looks back a little. The watch keeps no message twice. */
    static final Duration OVERLAP = Duration.ofMinutes(2);

    private final GraphClient graph;

    OutlookMailProvider(GraphClient graph) {
        this.graph = graph;
    }

    @Override
    public List<Header> search(AppUser inbox, String query, int max) throws IOException {
        String outlookQuery = OutlookQuery.fromGmail(query, LocalDate.now(ZoneOffset.UTC));
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("$select", HEADER_FIELDS);
        // Outlook also finds junk and deleted mail. Ask for more, so that enough is left without it.
        parameters.put("$top", String.valueOf(2 * max));
        if (outlookQuery.isEmpty()) {
            parameters.put("$orderby", "receivedDateTime desc");
        } else {
            // Graph gives search results newest first, and refuses $orderby with them.
            parameters.put("$search", "\"" + outlookQuery.replace("\\", "\\\\").replace("\"", "\\\"") + "\"");
        }
        JsonNode found = graph.get(inbox, "/me/messages", parameters).path("value");
        if (found.isEmpty()) {
            return List.of();
        }
        Set<String> ignored = ignoredFolders(inbox);
        List<JsonNode> kept = items(found)
                .filter(message -> !message.path("isDraft").asBoolean() && !ignored.contains(text(message, "parentFolderId")))
                .limit(max)
                .toList();
        List<Header> headers = new ArrayList<>();
        for (JsonNode message : kept) {
            List<String> attachments = message.path("hasAttachments").asBoolean()
                    ? attachmentsOf(inbox, text(message, "id")).map(attachment -> text(attachment, "name")).toList()
                    : List.of();
            headers.add(headerOf(message, attachments));
        }
        return headers;
    }

    @Override
    public Message read(AppUser inbox, String messageId) throws IOException {
        JsonNode message = graph.get(inbox, messagePath(messageId),
                Map.of("$select", "id,subject,from,toRecipients,receivedDateTime,hasAttachments,body"));
        List<Attachment> attachments = message.path("hasAttachments").asBoolean()
                ? attachmentsOf(inbox, messageId)
                        .map(attachment -> new Attachment(text(attachment, "name"), text(attachment, "contentType"),
                                attachment.path("size").asInt()))
                        .toList()
                : List.of();
        String to = items(message.path("toRecipients")).map(OutlookMailProvider::address).collect(Collectors.joining(", "));
        return new Message(messageId, address(message.path("from")), to, text(message, "subject"), receivedAt(message),
                MailText.of(bodyOf(message)), attachments);
    }

    @Override
    public byte[] download(AppUser inbox, String messageId, String attachmentName) throws IOException {
        String attachmentId = attachmentsOf(inbox, messageId)
                .filter(attachment -> attachmentName.equals(text(attachment, "name")))
                .map(attachment -> text(attachment, "id"))
                .findFirst()
                .orElseThrow(() -> new FileNotFoundException("Message %s has no attachment with that name".formatted(messageId)));
        return graph.getBytes(inbox, "%s/attachments/%s/$value".formatted(messagePath(messageId), MicrosoftHttp.encoded(attachmentId)));
    }

    /** The position is a time: the inbox is known up to it. It also proves that the grant still opens the inbox. */
    @Override
    public String positionOf(AppUser inbox) throws IOException {
        graph.get(inbox, "/me/mailFolders/inbox", Map.of("$select", "id"));
        return Instant.now().truncatedTo(ChronoUnit.SECONDS).toString();
    }

    /** The whole inbox: Outlook.com has no tab for marketing only, and its "Other" tab also gets bills. */
    @Override
    public NewMail newSince(AppUser inbox, String position, Instant lastCheck) throws IOException {
        Instant startedAt = Instant.now().truncatedTo(ChronoUnit.SECONDS);
        Map<String, String> parameters = new LinkedHashMap<>();
        parameters.put("$select", HEADER_FIELDS);
        parameters.put("$filter", "receivedDateTime ge " + Instant.parse(position).minus(OVERLAP));
        parameters.put("$orderby", "receivedDateTime asc");
        parameters.put("$top", String.valueOf(MAX_NEW_MESSAGES));
        List<Header> messages = items(graph.get(inbox, "/me/mailFolders/inbox/messages", parameters).path("value"))
                .map(message -> headerOf(message, List.of()))
                .toList();
        boolean reachedTheEnd = messages.size() < MAX_NEW_MESSAGES;
        return new NewMail(messages, (reachedTheEnd ? startedAt : messages.getLast().date()).toString());
    }

    /**
     * The address of the inbox that a new, unsaved grant opens.
     *
     * @throws NoInboxException if the Microsoft account has no Outlook inbox, for example an account made with a Gmail address
     */
    String addressOf(MicrosoftAuthService.Grant grant) throws IOException {
        try {
            graph.get(grant, "/me/mailFolders/inbox", Map.of("$select", "id"));
        } catch (GraphException e) {
            if (e.status() == 404 || e.code().startsWith("MailboxNot")) {
                throw new NoInboxException("This Microsoft account has no Outlook inbox.", e);
            }
            throw e;
        }
        JsonNode account = graph.get(grant, "/me", Map.of("$select", "mail,userPrincipalName"));
        String mail = text(account, "mail");
        return mail == null ? text(account, "userPrincipalName") : mail;
    }

    private Set<String> ignoredFolders(AppUser inbox) throws IOException {
        List<String> ids = new ArrayList<>();
        for (String folder : IGNORED_FOLDERS) {
            ids.add(text(graph.get(inbox, "/me/mailFolders/" + folder, Map.of("$select", "id")), "id"));
        }
        return Set.copyOf(ids);
    }

    private Stream<JsonNode> attachmentsOf(AppUser inbox, String messageId) throws IOException {
        JsonNode attachments = graph.get(inbox, messagePath(messageId) + "/attachments",
                Map.of("$select", "id,name,contentType,size,isInline"));
        return items(attachments.path("value"))
                .filter(attachment -> !attachment.path("isInline").asBoolean() && text(attachment, "name") != null);
    }

    private static String messagePath(String messageId) {
        return "/me/messages/" + MicrosoftHttp.encoded(messageId);
    }

    private static Header headerOf(JsonNode message, List<String> attachments) {
        return new Header(text(message, "id"), address(message.path("from")), text(message, "subject"),
                receivedAt(message), attachments);
    }

    private static String bodyOf(JsonNode message) {
        JsonNode body = message.path("body");
        String content = body.path("content").asText("");
        return "html".equalsIgnoreCase(body.path("contentType").asText()) ? MailText.fromHtml(content) : content;
    }

    /** Like "Tesco &lt;orders@tesco.com&gt;", as in a mail header. Null for a message with no sender. */
    private static String address(JsonNode recipient) {
        String name = text(recipient.path("emailAddress"), "name");
        String address = text(recipient.path("emailAddress"), "address");
        return name == null || name.equals(address) || address == null ? address : "%s <%s>".formatted(name, address);
    }

    private static Instant receivedAt(JsonNode message) {
        String received = text(message, "receivedDateTime");
        return received == null ? null : Instant.parse(received);
    }

    private static Stream<JsonNode> items(JsonNode array) {
        return StreamSupport.stream(array.spliterator(), false);
    }

    private static String text(JsonNode node, String field) {
        return node.path(field).asText(null);
    }
}
