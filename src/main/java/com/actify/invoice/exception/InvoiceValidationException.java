package com.actify.invoice.exception;

import com.actify.invoice.dto.FieldErrorDto;

import java.util.Collections;
import java.util.List;

/** Reports the invoice fields that need correction before the operation can continue. */
public class InvoiceValidationException extends RuntimeException {

    private final List<FieldErrorDto> fieldErrors;

    public InvoiceValidationException(String message) {
        this(message, Collections.<FieldErrorDto>emptyList());
    }

    public InvoiceValidationException(String message, List<FieldErrorDto> fieldErrors) {
        super(message);
        this.fieldErrors = fieldErrors;
    }

    public List<FieldErrorDto> getFieldErrors() {
        return fieldErrors;
    }
}
