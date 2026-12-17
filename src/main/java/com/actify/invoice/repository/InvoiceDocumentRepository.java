package com.actify.invoice.repository;

import com.actify.invoice.entity.InvoiceDocument;
import org.springframework.data.repository.Repository;

import java.util.Optional;

/** Finds the stored metadata needed to retrieve and verify an original PDF. */
public interface InvoiceDocumentRepository extends Repository<InvoiceDocument, String> {

    InvoiceDocument save(InvoiceDocument document);

    Optional<InvoiceDocument> findById(String id);
}
