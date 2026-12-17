package com.actify.invoice.exception;

/** Rejects an upload that fails the file checks before it reaches the extraction queue. */
public class InvalidInvoiceException extends RuntimeException {

    public InvalidInvoiceException(String message) {
        super(message);
    }
}
