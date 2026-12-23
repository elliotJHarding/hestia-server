package com.harding.hestia.entity.mail;

public enum MailAccessKind {
    /** search_mail: sender, subject, date and attachment names only. */
    SEARCH,
    /** read_mail: one whole message. read_attachment: one file of a message. */
    READ
}
