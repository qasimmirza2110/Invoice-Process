package com.actify.invoice.exception;

/** Reports storage or checksum failures without exposing private paths to the client. */
public class DocumentStorageException extends RuntimeException {

    public DocumentStorageException(String message) {
        super(message);
    }

    public DocumentStorageException(String message, Throwable cause) {
        super(message, cause);
    }
}
