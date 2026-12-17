package com.actify.invoice.exception;

/**
 * Rejects an action that is invalid for the current workflow state, such as approving an
 * unsubmitted invoice.
 */
public class WorkflowConflictException extends RuntimeException {

    public WorkflowConflictException(String message) {
        super(message);
    }
}
