package com.harding.hestia.entity.agent;

/** What Hestia tests before it trusts an agent's connection, in this order. */
public enum AgentCheck {
    /** Something answers at the address, over HTTPS on the public internet. */
    ADDRESS,
    /** The agent refuses a message with no key, and one with a wrong key. */
    KEY,
    /** The agent's own control page is not open to the internet at the same address. */
    CONTROL_PAGE,
    /** The agent answers a message, and uses Hestia's tools with its own key to do it. */
    REPLY
}
