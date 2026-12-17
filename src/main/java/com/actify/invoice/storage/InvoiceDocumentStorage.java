package com.actify.invoice.storage;

import com.actify.invoice.exception.DocumentNotFoundException;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.UUID;

/** Defines how to store, verify, read and clean up PDFs across local and remote storage. */
public interface InvoiceDocumentStorage {

    /** Stores the bytes under a new id and verifies them. Throws DocumentStorageException on any failure. */
    StoredDocument store(byte[] bytes);

    /** The stored bytes, checked against the SHA-256 recorded at upload. Missing -> DocumentNotFoundException. */
    byte[] read(String id, String expectedSha256);

    /** Compensation after a failed database transaction. Never throws. */
    void deleteQuietly(String id);

    boolean exists(String id);

    /**
     * Startup self-test (StorageStartupCheck): write, read back and remove a probe with THIS process's configuration.
     * Throws IllegalStateException with an actionable message (never a secret) when storage is unusable.
     */
    void verifyReady();

    /** True when the bytes are kept outside this machine, so they survive a new container. */
    boolean isRemote();

    /**
     * Only the canonical form of a UUID is a valid document id. Anything else (e.g. "../x") is "not found" without
     * touching the storage.
     */
    static String requireDocumentId(String id) {
        UUID uuid;
        try {
            uuid = UUID.fromString(id);
        } catch (IllegalArgumentException | NullPointerException e) {
            throw new DocumentNotFoundException();
        }
        // UUID.fromString accepts some non-canonical forms; only the canonical one is a valid id.
        if (!uuid.toString().equals(id)) {
            throw new DocumentNotFoundException();
        }
        return id;
    }

    static String sha256Hex(byte[] bytes) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(bytes);
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b));
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }
}
