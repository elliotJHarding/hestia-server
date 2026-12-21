package com.harding.hestia.entity.area;

/** What a house item is. */
public enum HouseItemKind {
    /** A safety check that repeats, like the boiler service or the alarms test. */
    CHECK,
    /** A thing the household owns, with its warranty. */
    APPLIANCE,
    /** A tradesperson the household used. */
    CONTACT
}
