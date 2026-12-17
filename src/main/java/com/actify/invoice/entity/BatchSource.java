package com.actify.invoice.entity;

/**
 * Records where the vendor selected the PDFs. All three sources use the same upload and validation
 * code.
 */
public enum BatchSource {
    LOCAL,
    GOOGLE_DRIVE,
    ONEDRIVE
}
