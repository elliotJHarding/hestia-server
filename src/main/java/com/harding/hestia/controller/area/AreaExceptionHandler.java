package com.harding.hestia.controller.area;

import com.harding.hestia.controller.calendar.HouseholdCalendarController;
import com.harding.hestia.controller.mail.MailController;
import com.harding.hestia.service.maps.StreetViewUnavailableException;
import com.harding.hestia.service.area.AlreadyAnsweredException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.NoSuchElementException;

/**
 * The area, mail and calendar services give a broken rule as an IllegalArgumentException and a missing item as a
 * NoSuchElementException, for both the app and the agent. Here they become 400 and 404, with the message.
 * A Street View that Hestia cannot reach is 503: the rest of the House area still works.
 */
@RestControllerAdvice(basePackageClasses = {AreaExceptionHandler.class, MailController.class, HouseholdCalendarController.class})
class AreaExceptionHandler {

    @ExceptionHandler(IllegalArgumentException.class)
    ProblemDetail badRequest(IllegalArgumentException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, e.getMessage());
    }

    @ExceptionHandler(NoSuchElementException.class)
    ProblemDetail notFound(NoSuchElementException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.NOT_FOUND, e.getMessage());
    }

    @ExceptionHandler(AlreadyAnsweredException.class)
    ProblemDetail alreadyAnswered(AlreadyAnsweredException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, e.getMessage());
    }

    @ExceptionHandler(StreetViewUnavailableException.class)
    ProblemDetail streetViewUnavailable(StreetViewUnavailableException e) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE, e.getMessage());
    }
}
