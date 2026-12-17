package com.actify.invoice.entity;

/**
 * Tracks the invoice from upload to decision. WorkflowTransitions lists the allowed moves. Older
 * rows may use CREATED or EXTRACTED. Keep names within the 20-character database limit.
 */
public enum InvoiceStatus {
    /** Entity default; never used by any flow. Kept so old values stay readable. */
    CREATED,
    PROCESSING,
    /** Legacy flow only: extracted and valid, outside the review/approval workflow. */
    EXTRACTED,
    FAILED,
    /** Accepted into a batch, PDF stored, waiting for the extraction worker. */
    QUEUED,
    /** Extracted (with or without problems); waiting for a reviewer. */
    NEEDS_REVIEW,
    /** A reviewer submitted a specific version; waiting for an admin decision. */
    PENDING_APPROVAL,
    APPROVED,
    REJECTED
}
