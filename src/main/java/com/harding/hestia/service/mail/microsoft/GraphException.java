package com.harding.hestia.service.mail.microsoft;

import java.io.IOException;

/** Microsoft Graph refused a call. The code is Graph's own, for example "ErrorItemNotFound". */
class GraphException extends IOException {

    private final int status;
    private final String code;

    GraphException(int status, String code, String message) {
        super("Microsoft Graph answered %d %s: %s".formatted(status, code, message));
        this.status = status;
        this.code = code;
    }

    int status() {
        return status;
    }

    String code() {
        return code;
    }
}
