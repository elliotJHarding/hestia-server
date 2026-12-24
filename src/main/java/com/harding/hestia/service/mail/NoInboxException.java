package com.harding.hestia.service.mail;

/** The account is real, but it has no inbox at this mail provider. Another account or provider can work. */
public class NoInboxException extends IllegalArgumentException {

    public NoInboxException(String message, Throwable cause) {
        super(message, cause);
    }
}
