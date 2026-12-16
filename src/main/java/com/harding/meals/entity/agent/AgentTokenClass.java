package com.harding.meals.entity.agent;

/**
 * What an agent token can reach. The main agent never reads a mail or document body:
 * only the reader agent can, and the reader agent has no other tools.
 */
public enum AgentTokenClass {
    /** Read tools, search_mail and the propose tools. */
    MAIN,
    /** read_mail, read_document, record_receipt and link_week only. */
    READER
}
