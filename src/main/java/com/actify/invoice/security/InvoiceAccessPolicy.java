package com.actify.invoice.security;

import com.actify.invoice.entity.Invoice;
import com.actify.invoice.exception.DocumentNotFoundException;
import com.actify.invoice.exception.InvoiceNotFoundException;
import com.actify.invoice.repository.InvoiceRepository;
import com.actify.invoice.user.Role;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Checks access to individual invoices and their PDFs. Vendors need ownership and reviewers need
 * an assignment.
 */
@Service
public class InvoiceAccessPolicy {

    private final CurrentUserService currentUser;
    private final InvoiceRepository invoiceRepository;

    public InvoiceAccessPolicy(CurrentUserService currentUser, InvoiceRepository invoiceRepository) {
        this.currentUser = currentUser;
        this.invoiceRepository = invoiceRepository;
    }

    /** 404 unless the invoice exists and the current user may read it. */
    @Transactional(readOnly = true)
    public void requireReadableInvoice(Long invoiceId) {
        AuthenticatedUser user = currentUser.require();
        if (user.isAdmin()) {
            return; // existence is still checked by the service (same 404)
        }
        Invoice invoice = invoiceRepository.findById(invoiceId).orElse(null);
        if (invoice == null || !canRead(user, invoice)) {
            throw new InvoiceNotFoundException(invoiceId);
        }
    }

    /**
     * A PDF is authorized through the invoice that owns it - never by its random document id alone.
     * A document that no invoice references is not served to anyone.
     */
    @Transactional(readOnly = true)
    public void requireReadableDocument(String documentId) {
        AuthenticatedUser user = currentUser.require();
        Invoice owner = invoiceRepository.findFirstBySourceDocument_IdOrderByIdAsc(documentId).orElse(null);
        if (owner == null || !canRead(user, owner)) {
            throw new DocumentNotFoundException();
        }
    }

    /**
     * Who may save a correction (PUT /api/invoices/{id}):
     *  - the ASSIGNED REVIEWER of a workflow invoice (the edit service then requires status NEEDS_REVIEW, else 409);
     *  - an ADMIN, but only on LEGACY invoices (the old single-file flow). Workflow invoices are never edited by an
     *    admin directly: the admin sends them back to the reviewer, so every change is reviewed (403).
     * Anyone who may not even read the invoice gets 404.
     */
    @Transactional(readOnly = true)
    public void requireCanCorrect(Long invoiceId) {
        requireCanCorrect(invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> new InvoiceNotFoundException(invoiceId)));
    }

    public void requireCanCorrect(Invoice invoice) {
        AuthenticatedUser user = currentUser.require();
        if (!canRead(user, invoice)) {
            throw new InvoiceNotFoundException(invoice.getId());
        }
        if (user.isAdmin() && !invoice.isLegacy()) {
            throw new AccessDeniedException("Administrators do not edit workflow invoices; send it back to the reviewer.");
        }
        if (!user.isAdmin() && user.getRole() != Role.REVIEWER) {
            throw new AccessDeniedException("Only the assigned reviewer can correct this invoice.");
        }
    }

    public boolean canRead(AuthenticatedUser user, Invoice invoice) {
        switch (user.getRole()) {
            case ADMIN:
                return true;
            case VENDOR:
                return user.getId().equals(invoice.getOwnerUserId());
            case REVIEWER:
                return user.getId().equals(invoice.getAssignedReviewerId());
            default:
                return false;
        }
    }
}
