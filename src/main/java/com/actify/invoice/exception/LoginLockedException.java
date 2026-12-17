package com.actify.invoice.exception;

/** Tells the caller to wait after too many unsuccessful login attempts. */
public class LoginLockedException extends RuntimeException {

    public LoginLockedException() {
        super("Too many failed login attempts. Try again in 15 minutes.");
    }
}
