package com.actify.invoice.exception;

/** Reports that the requested version does not exist for this invoice. */
public class VersionNotFoundException extends RuntimeException {

    public VersionNotFoundException(Long invoiceId, int versionNumber) {
        super("Invoice " + invoiceId + " has no version " + versionNumber);
    }
}
