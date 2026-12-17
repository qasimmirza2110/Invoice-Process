package com.actify.invoice.repository;

import com.actify.invoice.entity.ExtractionJob;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Uses PostgreSQL row locks to claim ready jobs in order. A second worker skips rows that another
 * worker already holds.
 */
public interface ExtractionJobRepository extends JpaRepository<ExtractionJob, Long> {

    /** Oldest ready job first. A row lock prevents concurrent workers from claiming the same invoice. */
    @Query(value = "select j.invoice_id from extraction_jobs j join invoices i on i.id = j.invoice_id "
            + "join upload_batches b on b.id = i.batch_id "
            + "where i.status = 'QUEUED' and j.next_attempt_at <= :now and b.automatic_extraction = true "
            + "order by j.queued_at, j.invoice_id limit 1 for update of j skip locked", nativeQuery = true)
    List<Long> lockNextEligible(@Param("now") LocalDateTime now);

    /** How many jobs lockNextEligible could pick right now (no lock; for the admin queue status). */
    @Query(value = "select count(*) from extraction_jobs j join invoices i on i.id = j.invoice_id "
            + "join upload_batches b on b.id = i.batch_id "
            + "where i.status = 'QUEUED' and j.next_attempt_at <= :now and b.automatic_extraction = true", nativeQuery = true)
    long countEligible(@Param("now") LocalDateTime now);

    /** Active QUEUED invoices whose next attempt lies in the future (retry back-off or a 429 / daily-quota deferral). */
    @Query(value = "select count(*) from extraction_jobs j join invoices i on i.id = j.invoice_id "
            + "join upload_batches b on b.id = i.batch_id "
            + "where i.status = 'QUEUED' and j.next_attempt_at > :now and b.automatic_extraction = true", nativeQuery = true)
    long countDeferred(@Param("now") LocalDateTime now);

    /** QUEUED invoices on hold: never sent to Gemini. */
    @Query(value = "select count(*) from invoices i left join upload_batches b on b.id = i.batch_id "
            + "where i.status = 'QUEUED' and coalesce(b.automatic_extraction, false) = false", nativeQuery = true)
    long countHeld();

    /** PROCESSING jobs whose worker claimed them before the cutoff (the worker probably died). */
    @Query("select j from ExtractionJob j where j.invoice.status = com.actify.invoice.entity.InvoiceStatus.PROCESSING "
            + "and j.claimedAt < :cutoff")
    List<ExtractionJob> findStaleClaims(@Param("cutoff") LocalDateTime cutoff);

    /** Rank the global ready queue once, then return only this batch's positions. */
    @Query(value = "select invoice_id, position from ("
            + "select j.invoice_id, i.batch_id, row_number() over (order by j.queued_at, j.invoice_id) as position "
            + "from extraction_jobs j join invoices i on i.id = j.invoice_id join upload_batches b on b.id = i.batch_id "
            + "where i.status = 'QUEUED' and j.next_attempt_at <= :now and b.automatic_extraction"
            + ") ready where batch_id = :batchId", nativeQuery = true)
    List<Object[]> queuePositions(@Param("batchId") Long batchId, @Param("now") LocalDateTime now);
}
