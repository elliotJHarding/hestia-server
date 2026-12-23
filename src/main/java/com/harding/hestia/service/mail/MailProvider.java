package com.harding.hestia.service.mail;

import com.google.api.client.auth.oauth2.TokenResponse;
import com.harding.hestia.entity.user.AppUser;

import java.io.IOException;
import java.time.Instant;
import java.util.List;

/** A member's inbox at the mail provider (Gmail). */
public interface MailProvider {

    /** The newest messages that match a Gmail search query: headers and attachment names, never a body. */
    List<Header> search(AppUser inbox, String query, int max) throws IOException;

    /** One whole message, with its text. */
    Message read(AppUser inbox, String messageId) throws IOException;

    /**
     * The bytes of one attachment of a message that {@link #read} gave. By name, because Gmail gives an attachment
     * a new id each time.
     */
    byte[] download(AppUser inbox, String messageId, String attachmentName) throws IOException;

    /** The address of the inbox that a new, unsaved grant opens. */
    String addressOf(TokenResponse grant) throws IOException;

    /** The newest position in the inbox. {@link #newSince} gives the mail after a position. */
    String positionOf(AppUser inbox) throws IOException;

    /**
     * The inbox mail that arrived after the position, without promotions and social mail, and the position to go on
     * from. A provider can forget an old position: then it gives the mail that arrived after the last check.
     *
     * @throws MailAccessLostException if the member's grant no longer opens the inbox
     */
    NewMail newSince(AppUser inbox, String position, Instant lastCheck) throws IOException;

    record NewMail(List<Header> messages, String position) {
    }

    record Header(String messageId, String from, String subject, Instant date, List<String> attachments) {
    }

    record Message(String messageId, String from, String to, String subject, Instant date, String text,
                   List<Attachment> attachments) {
    }

    record Attachment(String name, String mimeType, int sizeBytes) {
    }
}
