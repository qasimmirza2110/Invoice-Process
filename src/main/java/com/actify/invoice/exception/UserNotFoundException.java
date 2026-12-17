package com.actify.invoice.exception;

/** Reports that the account requested by the admin does not exist. */
public class UserNotFoundException extends RuntimeException {

    public UserNotFoundException(Long id) {
        super("User not found with id " + id);
    }
}
