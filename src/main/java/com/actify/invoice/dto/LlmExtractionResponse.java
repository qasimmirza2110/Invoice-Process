package com.actify.invoice.dto;

/** Keeps the extracted invoice and token counts from the same provider call together. */
public class LlmExtractionResponse {

    private final InvoiceExtractionResult invoice;
    private final TokenUsage tokenUsage;     // may be null if the provider gave no metadata

    public LlmExtractionResponse(InvoiceExtractionResult invoice, TokenUsage tokenUsage) {
        this.invoice = invoice;
        this.tokenUsage = tokenUsage;
    }

    public InvoiceExtractionResult getInvoice() { return invoice; }
    public TokenUsage getTokenUsage() { return tokenUsage; }
}
