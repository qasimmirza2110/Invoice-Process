package com.actify.invoice.llm;

import com.actify.invoice.dto.LlmExtractionResponse;

/** Defines the PDF extraction operation so queue tests can substitute a local implementation. */
public interface LlmInvoiceExtractor {

    /**
     * Sends the whole PDF (all pages) in ONE request.
     *
     * @return the extracted invoice plus the token usage reported in the same response
     * @throws com.actify.invoice.exception.InvoiceExtractionException if the provider fails
     *         or returns something that cannot be parsed
     */
    LlmExtractionResponse extract(byte[] pdfBytes);
}
