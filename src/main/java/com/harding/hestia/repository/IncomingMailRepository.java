package com.harding.hestia.repository;

import com.harding.hestia.entity.mail.IncomingMail;
import com.harding.hestia.entity.mail.MailTriage;
import com.harding.hestia.entity.user.AppUser;
import org.springframework.data.domain.Limit;
import org.springframework.data.repository.ListCrudRepository;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface IncomingMailRepository extends ListCrudRepository<IncomingMail, UUID> {

    boolean existsByInboxAndMessageId(AppUser inbox, String messageId);

    /** The mail that no triage has taken, oldest first. */
    List<IncomingMail> findAllByInboxAndTriageIsNullOrderByQueuedAt(AppUser inbox, Limit limit);

    List<IncomingMail> findAllByTriageOrderByReceivedAt(MailTriage triage);

    void deleteAllByInboxAndTriageIsNull(AppUser inbox);

    void deleteAllByInbox(AppUser inbox);

    void deleteAllByTriage_FinishedAtBefore(Instant time);
}
