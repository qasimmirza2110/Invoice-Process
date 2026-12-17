package com.actify.invoice.exception;

/** Signals that the requested original PDF is missing or unavailable to the caller. */
public class DocumentNotFoundException extends RuntimeException {

    public DocumentNotFoundException() {
        super("Document not found");
    }
}
