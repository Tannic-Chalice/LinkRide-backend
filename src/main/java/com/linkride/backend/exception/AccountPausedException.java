package com.linkride.backend.exception;

import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;

/** 403 that the app recognises, so it can show its "account paused" screen. */
public class AccountPausedException extends ResponseStatusException {

    public AccountPausedException(String reason) {
        super(HttpStatus.FORBIDDEN, reason);
    }
}
