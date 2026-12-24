package com.harding.hestia.service.mail;

import com.harding.hestia.entity.mail.MailConnection;
import com.harding.hestia.entity.mail.MailProviderKind;
import com.harding.hestia.entity.user.AppUser;
import com.harding.hestia.repository.MailConnectionRepository;
import com.harding.hestia.service.mail.google.GmailMailProvider;
import com.harding.hestia.service.mail.microsoft.OutlookMailProvider;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/** Sends each call to the provider of the inbox that the member connected. */
@Primary
@Component
public class MemberMailProvider implements MailProvider {

    private final MailConnectionRepository connections;
    private final GmailMailProvider gmail;
    private final OutlookMailProvider outlook;

    public MemberMailProvider(MailConnectionRepository connections, GmailMailProvider gmail, OutlookMailProvider outlook) {
        this.connections = connections;
        this.gmail = gmail;
        this.outlook = outlook;
    }

    @Override
    public List<Header> search(AppUser inbox, String query, int max) throws IOException {
        return providerOf(inbox).search(inbox, query, max);
    }

    @Override
    public Message read(AppUser inbox, String messageId) throws IOException {
        return providerOf(inbox).read(inbox, messageId);
    }

    @Override
    public byte[] download(AppUser inbox, String messageId, String attachmentName) throws IOException {
        return providerOf(inbox).download(inbox, messageId, attachmentName);
    }

    @Override
    public String positionOf(AppUser inbox) throws IOException {
        return providerOf(inbox).positionOf(inbox);
    }

    @Override
    public NewMail newSince(AppUser inbox, String position, Instant lastCheck) throws IOException {
        return providerOf(inbox).newSince(inbox, position, lastCheck);
    }

    private MailProvider providerOf(AppUser inbox) {
        MailProviderKind kind = connections.findByMember(inbox).map(MailConnection::getProvider).orElse(MailProviderKind.GMAIL);
        return switch (kind) {
            case GMAIL -> gmail;
            case OUTLOOK -> outlook;
        };
    }
}
