package com.actify.invoice.exception;

/** Uses one login failure message so a caller cannot tell whether an account exists. */
public class AuthenticationFailedException extends RuntimeException {

    public AuthenticationFailedException() {
        super("Invalid email or password.");
    }
}
