package com.actify.invoice.exception;

/**
 * Reports account changes that conflict with existing users or would remove the last active admin.
 */
public class UserConflictException extends RuntimeException {

    public UserConflictException(String message) {
        super(message);
    }
}
