package com.harding.hestia.service.mail;

import com.harding.hestia.entity.mail.MailAccess;
import com.harding.hestia.entity.mail.MailAccessKind;
import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.entity.user.FamilyGroup;
import com.harding.hestia.repository.MailAccessRepository;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.service.area.Households;
import com.harding.hestia.service.mail.MailProvider.Attachment;
import com.harding.hestia.service.mail.MailProvider.Header;
import com.harding.hestia.service.mail.MailProvider.Message;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.NoSuchElementException;
import java.util.UUID;
import java.util.concurrent.Callable;

/**
 * The household agent's access to the connected inboxes of the household. Each search of an inbox,
 * and each message read, goes in the mail access log, and the hourly limits count those entries.
 * Not transactional: it calls the mail provider for each inbox.
 */
@Service
public class HouseholdMailService {

    private static final Logger log = LoggerFactory.getLogger(HouseholdMailService.class);

    public record FoundMail(String id, String inbox, String from, String subject, Instant date, List<String> attachments) {
    }

    public record MailSearch(List<FoundMail> messages, List<String> inboxesSearched, List<String> inboxesNotSearched) {
    }

    public record MailMessage(String id, String inbox, String from, String to, String subject, Instant date,
                              String text, List<Attachment> attachments) {
    }

    public record AttachmentText(String messageId, String name, String text) {
    }

    static final int MAX_ATTACHMENT_BYTES = 10 * 1024 * 1024;

    private final MailProvider mailProvider;
    private final MailConnectionRepository connectionRepository;
    private final MailAccessRepository accessRepository;
    private final Households households;
    private final int searchesPerHour;
    private final int readsPerHour;

    public HouseholdMailService(MailProvider mailProvider, MailConnectionRepository connectionRepository,
                                MailAccessRepository accessRepository, Households households,
                                @Value("${hestia.mail.inbox-searches-per-hour:60}") int searchesPerHour,
                                @Value("${hestia.mail.reads-per-hour:200}") int readsPerHour) {
        this.mailProvider = mailProvider;
        this.connectionRepository = connectionRepository;
        this.accessRepository = accessRepository;
        this.households = households;
        this.searchesPerHour = searchesPerHour;
        this.readsPerHour = readsPerHour;
    }

    /** Searches every connected inbox in the household, or only the inbox of the named member. Newest first. */
    public MailSearch search(UUID householdId, UUID agentTokenId, String query, String memberName, int max) {
        FamilyGroup household = households.get(householdId);
        List<AppUser> inboxes = connectionRepository.findAllByMember_FamilyGroup(household).stream()
                .map(MailConnection::getMember)
                .filter(member -> memberName == null || nameOf(member).equalsIgnoreCase(memberName))
                .toList();
        if (inboxes.isEmpty()) {
            throw new NoSuchElementException(memberName == null
                    ? "No member of the household has connected an inbox."
                    : "%s has not connected an inbox.".formatted(memberName));
        }

        List<FoundMail> found = new ArrayList<>();
        List<String> searched = new ArrayList<>();
        List<String> notSearched = new ArrayList<>();
        for (AppUser inbox : inboxes) {
            requireBelowLimit(household, MailAccessKind.SEARCH, searchesPerHour);
            try {
                List<Header> headers = mailProvider.search(inbox, query, max);
                accessRepository.save(MailAccess.search(inbox, agentTokenId, query, headers.size()));
                headers.forEach(header -> found.add(foundMail(inbox, header)));
                searched.add(nameOf(inbox));
            } catch (MailLimitReachedException e) {
                throw e;
            } catch (IllegalArgumentException e) {
                notSearched.add("%s: %s".formatted(nameOf(inbox), e.getMessage()));
            } catch (Exception e) {
                log.warn("Could not search the inbox of member {}", inbox.getId(), e);
                notSearched.add("%s: the mail provider refused the search".formatted(nameOf(inbox)));
            }
        }
        List<FoundMail> newestFirst = found.stream()
                .sorted(Comparator.comparing(FoundMail::date, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(max)
                .toList();
        return new MailSearch(newestFirst, searched, notSearched);
    }

    /** Reads one message that {@link #search} found. */
    public MailMessage read(UUID householdId, UUID agentTokenId, String id) {
        FamilyGroup household = households.get(householdId);
        MailId mailId = MailId.parse(id);
        AppUser inbox = inboxOf(household, mailId);
        requireBelowLimit(household, MailAccessKind.READ, readsPerHour);

        Message message = fromProvider(inbox, mailId, () -> mailProvider.read(inbox, mailId.messageId()));
        accessRepository.save(MailAccess.read(inbox, agentTokenId, mailId.messageId(), message.subject()));
        return new MailMessage(id, nameOf(inbox), message.from(), message.to(), message.subject(), message.date(),
                message.text(), message.attachments());
    }

    /**
     * The text of one PDF attachment. It counts as one read, also when the PDF gives no text.
     *
     * @throws IllegalArgumentException if the message has no such attachment, or Hestia cannot get text from it
     */
    public AttachmentText readAttachment(UUID householdId, UUID agentTokenId, String id, String name) {
        FamilyGroup household = households.get(householdId);
        MailId mailId = MailId.parse(id);
        AppUser inbox = inboxOf(household, mailId);
        requireBelowLimit(household, MailAccessKind.READ, readsPerHour);

        Message message = fromProvider(inbox, mailId, () -> mailProvider.read(inbox, mailId.messageId()));
        requireReadable(attachmentOf(message, name));
        byte[] pdf = fromProvider(inbox, mailId, () -> mailProvider.download(inbox, mailId.messageId(), name));
        accessRepository.save(MailAccess.read(inbox, agentTokenId, mailId.messageId(),
                "%s, from: %s".formatted(name, message.subject())));
        return new AttachmentText(id, name, PdfText.of(pdf));
    }

    private static Attachment attachmentOf(Message message, String name) {
        return message.attachments().stream()
                .filter(attachment -> attachment.name().equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("The message has no attachment '%s'. It has: %s."
                        .formatted(name, message.attachments().stream().map(Attachment::name).toList())));
    }

    private static void requireReadable(Attachment attachment) {
        boolean isPdf = "application/pdf".equalsIgnoreCase(attachment.mimeType())
                || attachment.name().toLowerCase(Locale.ROOT).endsWith(".pdf");
        if (!isPdf) {
            throw new IllegalArgumentException("Hestia can read only PDF attachments, and '%s' is %s."
                    .formatted(attachment.name(), attachment.mimeType()));
        }
        if (attachment.sizeBytes() > MAX_ATTACHMENT_BYTES) {
            throw new IllegalArgumentException("'%s' is too large. Hestia reads attachments up to %d MB."
                    .formatted(attachment.name(), MAX_ATTACHMENT_BYTES / (1024 * 1024)));
        }
    }

    private AppUser inboxOf(FamilyGroup household, MailId mailId) {
        return connectionRepository.findAllByMember_FamilyGroup(household).stream()
                .map(MailConnection::getMember)
                .filter(member -> member.getId().equals(mailId.memberId()))
                .findFirst()
                .orElseThrow(() -> new NoSuchElementException("No connected inbox in the household has the message " + mailId));
    }

    private static <T> T fromProvider(AppUser inbox, MailId mailId, Callable<T> call) {
        try {
            return call.call();
        } catch (MailLimitReachedException e) {
            throw e;
        } catch (Exception e) {
            log.warn("Could not read message {} of member {}", mailId.messageId(), inbox.getId(), e);
            throw new NoSuchElementException("The mail provider refused to give the message " + mailId);
        }
    }

    /** True if the household can make this many more searches and reads in the coming hour. */
    public boolean hasRoomThisHour(FamilyGroup household, int searches, int reads) {
        return usedLastHour(household, MailAccessKind.SEARCH) + searches <= searchesPerHour
                && usedLastHour(household, MailAccessKind.READ) + reads <= readsPerHour;
    }

    private void requireBelowLimit(FamilyGroup household, MailAccessKind kind, int perHour) {
        if (usedLastHour(household, kind) >= perHour) {
            throw new MailLimitReachedException("The household used its %d mail %s for this hour. Try again later."
                    .formatted(perHour, kind == MailAccessKind.SEARCH ? "inbox searches" : "reads"));
        }
    }

    private long usedLastHour(FamilyGroup household, MailAccessKind kind) {
        return accessRepository.countByHouseholdAndKindAndAccessedAtAfter(household, kind, OffsetDateTime.now().minusHours(1));
    }

    /** The id that read_mail takes for a message in the member's inbox. */
    static String mailId(AppUser inbox, String messageId) {
        return new MailId(inbox.getId(), messageId).toString();
    }

    private static FoundMail foundMail(AppUser inbox, Header header) {
        return new FoundMail(mailId(inbox, header.messageId()), nameOf(inbox),
                header.from(), header.subject(), header.date(), header.attachments());
    }

    private static String nameOf(AppUser member) {
        return member.getPublicDetails() == null ? member.getEmail() : member.getPublicDetails().getName();
    }

    /** The id that the agent sees: the member whose inbox holds the message, and the provider's message id. */
    record MailId(Long memberId, String messageId) {

        static MailId parse(String id) {
            String[] parts = id == null ? new String[0] : id.split(":", 2);
            try {
                if (parts.length == 2 && !parts[1].isBlank()) {
                    return new MailId(Long.parseLong(parts[0]), parts[1]);
                }
            } catch (NumberFormatException e) {
                // Falls through to the error below.
            }
            throw new IllegalArgumentException("id must be an id from search_mail, not '%s'.".formatted(id));
        }

        @Override
        public String toString() {
            return memberId + ":" + messageId;
        }
    }
}
