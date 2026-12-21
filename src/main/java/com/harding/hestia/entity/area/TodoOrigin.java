package com.harding.hestia.entity.area;

/** Who made a todo. */
public enum TodoOrigin {
    /** A member, in the app. */
    MEMBER,
    /** The household agent, from an email or a chat. */
    AGENT,
    /** Hestia's own rules, from a date that is near or past. Such a todo closes itself when the need is gone. */
    RULE
}
