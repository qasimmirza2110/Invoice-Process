package com.actify.invoice.dto;

/** Points to a field that needs attention, including a specific line item when applicable. */
public class FieldErrorDto {

    private final String field;
    private final String message;

    public FieldErrorDto(String field, String message) {
        this.field = field;
        this.message = message;
    }

    public String getField() { return field; }
    public String getMessage() { return message; }
}
