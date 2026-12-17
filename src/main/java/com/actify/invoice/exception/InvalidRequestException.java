package com.actify.invoice.exception;

import com.actify.invoice.dto.FieldErrorDto;

import java.util.List;

/** Reports malformed input, such as a missing version number or an unsupported source. */
public class InvalidRequestException extends RuntimeException {

    private final List<FieldErrorDto> fieldErrors;

    public InvalidRequestException(String message, List<FieldErrorDto> fieldErrors) {
        super(message);
        this.fieldErrors = fieldErrors;
    }

    public List<FieldErrorDto> getFieldErrors() {
        return fieldErrors;
    }
}
