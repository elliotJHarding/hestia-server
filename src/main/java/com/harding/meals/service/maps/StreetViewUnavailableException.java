package com.harding.meals.service.maps;

/** Hestia cannot reach Google Street View: no key is set, or Google refused or failed. */
public class StreetViewUnavailableException extends RuntimeException {

    public StreetViewUnavailableException(String message) {
        super(message);
    }
}
