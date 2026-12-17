package com.actify.invoice.repository;

import com.actify.invoice.entity.InvoiceWorkflowEvent;
import org.springframework.data.repository.Repository;

import java.util.List;

/** Appends workflow events and reads the history used to explain a decision. */
public interface InvoiceWorkflowEventRepository extends Repository<InvoiceWorkflowEvent, Long> {

    InvoiceWorkflowEvent save(InvoiceWorkflowEvent event);

    List<InvoiceWorkflowEvent> findByInvoiceIdOrderByIdAsc(Long invoiceId);
}
