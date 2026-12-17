package com.actify.invoice.storage;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Checks the storage settings before accepting uploads. Render needs remote storage because its
 * local files can disappear on restart.
 */
@Component
@ConditionalOnProperty(name = "invoice.storage.verify-on-startup", havingValue = "true")
public class StorageStartupCheck {

    private static final Logger log = LoggerFactory.getLogger(StorageStartupCheck.class);

    @Autowired
    public StorageStartupCheck(InvoiceDocumentStorage storage,
                               @Value("${invoice.storage.require-remote:false}") boolean requireRemote) {
        if (requireRemote && !storage.isRemote()) {
            throw new IllegalStateException("REFUSING to start: this profile needs remote document storage, but "
                    + "invoice.storage.type is not \"s3\". Uploaded PDFs would be lost on the next deploy or restart. "
                    + "Configure the private bucket (INVOICE_S3_* variables, docs/RENDER_DEPLOYMENT.md) and remove any "
                    + "INVOICE_STORAGE_TYPE override.");
        }
        storage.verifyReady();
        log.info("Invoice PDF storage verified ({})", storage.isRemote() ? "remote bucket" : "local folder");
    }

    public StorageStartupCheck(InvoiceDocumentStorage storage) {
        this(storage, false);
    }
}
