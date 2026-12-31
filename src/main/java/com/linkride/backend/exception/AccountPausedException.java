package com.linkride.backend.exception;

/** The caller's college has paused or blocked their account. */
public class AccountPausedException extends RuntimeException {

    public AccountPausedException() {
        super("Your college has paused rides for this account.");
    }
}
