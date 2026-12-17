package com.actify.invoice.repository;

import com.actify.invoice.entity.InvoiceVersion;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

/**
 * Appends snapshots and looks up version history. Existing snapshots stay unchanged when new
 * corrections are saved.
 */
public interface InvoiceVersionRepository extends Repository<InvoiceVersion, Long> {

    InvoiceVersion save(InvoiceVersion version);

    /** 0 when the invoice has no versions yet (FAILED uploads and invoices from before version history). */
    @Query("select coalesce(max(v.versionNumber), 0) from InvoiceVersion v where v.invoice.id = :invoiceId")
    int findCurrentVersionNumber(@Param("invoiceId") Long invoiceId);

    List<InvoiceVersion> findByInvoice_IdOrderByVersionNumberDesc(Long invoiceId);

    Optional<InvoiceVersion> findByInvoice_IdAndVersionNumber(Long invoiceId, Integer versionNumber);
}
