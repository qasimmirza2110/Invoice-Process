package com.actify.invoice.user;

/** Defines the three account roles used by the route rules and invoice access checks. */
public enum Role {
    /** Manages users, sees every invoice, does the final approval. */
    ADMIN,
    /** Uploads invoices and sees only their own uploads. */
    VENDOR,
    /** Reviews and corrects invoices assigned to them. */
    REVIEWER
}
