package com.harding.meals.controller.area;

import com.harding.meals.controller.mail.MailController;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.NoSuchElementException;

/**
 * The area and mail services give a broken rule as an IllegalArgumentException and a missing item as a
 * NoSuchElementException, for both the app and the agent. Here they become 400 and 404, with the message.
 */
@RestControllerAdvice(basePackageClasses = {AreaExceptionHandler.class, MailController.class})
class AreaExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail badRequest(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(NoSuchElementException.class)
    ProblemDetail notFound(NoSuchElementException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }
}
