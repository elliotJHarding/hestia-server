package com.harding.hestia.service.mail;

import java.io.IOException;

/** The member's grant no longer opens the inbox: it expired, or the member ended it. Only a new consent helps. */
public class MailAccessLostException extends IOException {

    public MailAccessLostException(String message, Throwable cause) {
        super(message, cause);
    }
}
