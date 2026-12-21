package com.harding.hestia.entity.area;

/** Whether the cover is in force. A failed payment is not a status: it is an open PAYMENT todo on the policy. */
public enum PolicyStatus {
    ACTIVE,
    /** The policy ended or was cancelled. */
    ENDED,
    /** No email confirms that the cover is in force. */
    UNCONFIRMED
}
