package com.harding.hestia.service.area;

/** Another member answered the question first. This member must see that answer before they change it. */
public class AlreadyAnsweredException extends RuntimeException {

    AlreadyAnsweredException(String memberName, String answer) {
        super("%s already answered: %s".formatted(memberName, answer));
    }
}
