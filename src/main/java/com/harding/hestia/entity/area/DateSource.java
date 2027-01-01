package com.harding.hestia.entity.area;

/**
 * Where an area date came from, so that the app can show how far to trust it.
 * A member's date always wins over the others.
 */
public enum DateSource {
    /** A member typed it. */
    MEMBER,
    /** The agent read it in an email. */
    EMAIL,
    /** The agent read it in a household calendar. */
    CALENDAR,
    /** The agent worked it out from a yearly cycle, for example the last MOT plus one year. */
    ESTIMATED,
    /** The DVLA vehicle record. */
    DVLA,
    /** The DVSA MOT history. */
    DVSA
}
