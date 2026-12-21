package com.harding.hestia.service.calendar;

/** Google refused a calendar request. The message is for the agent and the member. */
public class CalendarRefusedException extends RuntimeException {

    private final boolean grantTooNarrow;

    private CalendarRefusedException(String message, boolean grantTooNarrow, Throwable cause) {
        super(message, cause);
        this.grantTooNarrow = grantTooNarrow;
    }

    /** The member's grant ended, or it does not cover changes to events. */
    public static CalendarRefusedException grantTooNarrow(Throwable cause) {
        return new CalendarRefusedException(
                "Google no longer lets Hestia manage this member's calendar. They must connect it again in Household.", true, cause);
    }

    public static CalendarRefusedException because(String reason, Throwable cause) {
        return new CalendarRefusedException(reason, false, cause);
    }

    public boolean isGrantTooNarrow() {
        return grantTooNarrow;
    }
}
