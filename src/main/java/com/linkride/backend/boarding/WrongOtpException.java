package com.linkride.backend.boarding;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/**
 * A wrong code was typed. It has its own type so the failed-attempt count can be committed while
 * the request still fails; without that the attempt limit never triggers.
 */
class WrongOtpException extends ResponseStatusException {

    WrongOtpException(String reason) {
        super(HttpStatus.CONFLICT, reason);
    }
}
