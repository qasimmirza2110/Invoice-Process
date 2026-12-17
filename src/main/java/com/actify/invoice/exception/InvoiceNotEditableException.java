package com.actify.invoice.exception;

/** Stops corrections when the invoice has moved out of an editable state. */
public class InvoiceNotEditableException extends RuntimeException {

    public InvoiceNotEditableException(Long id, Object status) {
        super("Invoice " + id + " has status " + status + " and cannot be corrected. Only EXTRACTED (legacy) or NEEDS_REVIEW invoices can be edited.");
    }
}
