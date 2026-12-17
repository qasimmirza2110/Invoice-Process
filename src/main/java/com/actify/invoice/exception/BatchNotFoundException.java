package com.actify.invoice.exception;

/** Returns the same result for a missing batch and a batch owned by another vendor. */
public class BatchNotFoundException extends RuntimeException {

    public BatchNotFoundException(Long id) {
        super("Batch not found with id " + id);
    }
}
