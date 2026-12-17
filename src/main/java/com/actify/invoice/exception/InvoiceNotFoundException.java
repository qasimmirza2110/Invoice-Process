package com.actify.invoice.exception;

/** Returns 404 when the invoice is missing or the caller cannot view it. */
public class InvoiceNotFoundException extends RuntimeException {

    public InvoiceNotFoundException(Long id) {
        super("Invoice not found with id " + id);
    }
}
