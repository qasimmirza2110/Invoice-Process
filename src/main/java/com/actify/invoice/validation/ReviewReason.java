package com.actify.invoice.validation;

/** Describes a field that needs attention and the check that flagged it. */
public final class ReviewReason {

    private final ReviewReasonCode code;
    private final String field;
    private final String message;

    public ReviewReason(ReviewReasonCode code, String field, String message) {
        this.code = code;
        this.field = field;
        this.message = message;
    }

    public ReviewReasonCode getCode() { return code; }
    public String getField() { return field; }
    public String getMessage() { return message; }

    @Override
    public String toString() {
        return code + " " + field + ": " + message;
    }
}
