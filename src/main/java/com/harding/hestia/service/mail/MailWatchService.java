package com.harding.hestia.service.mail;

import com.harding.hestia.entity.mail.IncomingMail;
import com.harding.hestia.entity.mail.MailWatch;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.IncomingMailRepository;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.repository.MailTriageRepository;
import com.harding.hestia.repository.MailWatchRepository;
import com.harding.hestia.service.mail.MailProvider.NewMail;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;

import java.io.IOException;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Looks for new mail in the inboxes that members let Hestia watch, and queues it for {@link MailTriageService}.
 * It does not use the agent. The calls to the mail providers run outside a transaction.
 */
@Service
public class MailWatchService {

    private static final Logger log = LoggerFactory.getLogger(MailWatchService.class);

    private final MailProvider mailProvider;
    private final MailConnectionRepository connections;
    private final MailWatchRepository watches;
    private final IncomingMailRepository incomingMail;
    private final MailTriageRepository triages;
    private final TransactionTemplate transaction;

    public MailWatchService(MailProvider mailProvider, MailConnectionRepository connections, MailWatchRepository watches,
                            IncomingMailRepository incomingMail, MailTriageRepository triages,
                            TransactionTemplate transaction) {
        this.mailProvider = mailProvider;
        this.connections = connections;
        this.watches = watches;
        this.incomingMail = incomingMail;
        this.triages = triages;
        this.transaction = transaction;
    }

    public Optional<MailWatch> watchOf(AppUser member) {
        return watches.findByMember(member);
    }

    /** Watches for the mail that arrives from now on. */
    public MailWatch turnOn(AppUser member) throws IOException {
        if (member.getFamilyGroup() == null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Join a household before Hestia watches your inbox.");
        }
        if (connections.findByMember(member).isEmpty()) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Connect your inbox before Hestia watches it.");
        }
        MailWatch watch = watches.findByMember(member).orElseGet(() -> new MailWatch(member));
        if (watch.isEnabled()) {
            return watch;
        }
        try {
            watch.turnOn(mailProvider.positionOf(member), Instant.now());
        } catch (MailAccessLostException e) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The connection to your inbox ended. Connect it again.", e);
        }
        return watches.save(watch);
    }

    public Optional<MailWatch> turnOff(AppUser member) {
        return transaction.execute(status -> {
            incomingMail.deleteAllByInboxAndTriageIsNull(member);
            Optional<MailWatch> watch = watches.findByMember(member);
            watch.ifPresent(MailWatch::turnOff);
            return watch;
        });
    }

    /** The member connected the inbox again. */
    public void accessRestored(AppUser member) {
        transaction.executeWithoutResult(status -> watches.findByMember(member).ifPresent(MailWatch::accessRestored));
    }

    /** The member disconnected the inbox, so what Hestia noted about its mail goes too. */
    public void forget(AppUser member) {
        transaction.executeWithoutResult(status -> {
            incomingMail.deleteAllByInbox(member);
            triages.deleteAllByMember(member);
            watches.findByMember(member).ifPresent(watches::delete);
        });
    }

    @Scheduled(fixedDelayString = "${hestia.mail-watch.interval-ms:300000}")
    public void checkAll() {
        watches.findAllByEnabledTrue().forEach(this::check);
    }

    private void check(MailWatch watch) {
        AppUser inbox = watch.getMember();
        Instant now = Instant.now();
        try {
            NewMail newMail = mailProvider.newSince(inbox, watch.getPosition(), watch.getCheckedAt());
            transaction.executeWithoutResult(status -> unchanged(watch).ifPresent(current -> {
                newMail.messages().stream()
                        .filter(mail -> !incomingMail.existsByInboxAndMessageId(inbox, mail.messageId()))
                        .forEach(mail -> incomingMail.save(new IncomingMail(inbox, mail.messageId(), mail.from(),
                                mail.subject(), mail.date(), now)));
                current.checked(newMail.position(), now);
            }));
        } catch (MailAccessLostException e) {
            log.warn("Hestia can no longer read the inbox of member {}: {}", inbox.getId(), e.getMessage());
            transaction.executeWithoutResult(status -> unchanged(watch).ifPresent(current -> current.accessLost(now)));
        } catch (Exception e) {
            // The position stays, so the next check finds the same mail.
            log.warn("Could not check the inbox of member {} for new mail", inbox.getId(), e);
        }
    }

    /** The stored watch, unless the member turned it off or on again while the mail provider answered. */
    private Optional<MailWatch> unchanged(MailWatch checked) {
        UUID id = checked.getId();
        return watches.findById(id)
                .filter(MailWatch::isEnabled)
                .filter(current -> current.getPosition().equals(checked.getPosition()));
    }
}
