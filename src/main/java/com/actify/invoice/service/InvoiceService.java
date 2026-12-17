package com.actify.invoice.service;

import com.actify.invoice.dto.InvoiceResponse;

/** Defines the read operation used by the invoice detail endpoint. */
public interface InvoiceService {

    InvoiceResponse getInvoice(Long id);
}
