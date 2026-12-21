package com.harding.hestia.entity.agent;

/**
 * What an agent token can reach. The main agent answers members in app chats. The reader agent does
 * unattended jobs on mail, and has no tools outside them.
 */
public enum AgentTokenClass {
    /** Read tools, search_mail, read_mail, the record tools and the propose tools. */
    MAIN,
    /** read_mail, the car and policy tools, and later read_document, record_receipt and link_week. */
    READER
}
