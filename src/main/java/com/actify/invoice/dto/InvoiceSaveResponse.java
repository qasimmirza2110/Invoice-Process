package com.actify.invoice.dto;

/** Tells the caller whether a correction changed any values and returns the current invoice. */
public class InvoiceSaveResponse {

    private final boolean changed;
    private final InvoiceResponse invoice;

    public InvoiceSaveResponse(boolean changed, InvoiceResponse invoice) {
        this.changed = changed;
        this.invoice = invoice;
    }

    public boolean isChanged() { return changed; }
    public InvoiceResponse getInvoice() { return invoice; }
}
