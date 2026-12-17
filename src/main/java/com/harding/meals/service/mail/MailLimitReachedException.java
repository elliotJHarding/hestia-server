package com.harding.meals.service.mail;

/** The household's agent used all of its mail searches or reads for this hour. */
public class MailLimitReachedException extends RuntimeException {

    public MailLimitReachedException(String message) {
        super(message);
    }
}
