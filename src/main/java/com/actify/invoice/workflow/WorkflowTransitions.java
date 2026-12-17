package com.actify.invoice.workflow;

import com.actify.invoice.entity.InvoiceStatus;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * Lists the allowed next states for a batch invoice. A new upload starts at QUEUED and a failed
 * job can be requeued by an admin.
 */
public final class WorkflowTransitions {

    private static final Map<InvoiceStatus, Set<InvoiceStatus>> ALLOWED = new EnumMap<>(InvoiceStatus.class);

    static {
        ALLOWED.put(InvoiceStatus.QUEUED, EnumSet.of(InvoiceStatus.PROCESSING));
        ALLOWED.put(InvoiceStatus.PROCESSING, EnumSet.of(InvoiceStatus.QUEUED, InvoiceStatus.NEEDS_REVIEW, InvoiceStatus.FAILED));
        ALLOWED.put(InvoiceStatus.NEEDS_REVIEW, EnumSet.of(InvoiceStatus.PENDING_APPROVAL));
        ALLOWED.put(InvoiceStatus.PENDING_APPROVAL,
                EnumSet.of(InvoiceStatus.NEEDS_REVIEW, InvoiceStatus.APPROVED, InvoiceStatus.REJECTED));
        ALLOWED.put(InvoiceStatus.APPROVED, EnumSet.of(InvoiceStatus.NEEDS_REVIEW));
        ALLOWED.put(InvoiceStatus.REJECTED, EnumSet.of(InvoiceStatus.NEEDS_REVIEW));
        ALLOWED.put(InvoiceStatus.FAILED, EnumSet.of(InvoiceStatus.QUEUED));
    }

    private WorkflowTransitions() {
    }

    /** from == null means "a new invoice"; the only allowed first status is QUEUED. */
    public static boolean isAllowed(InvoiceStatus from, InvoiceStatus to) {
        if (from == null) {
            return to == InvoiceStatus.QUEUED;
        }
        return ALLOWED.getOrDefault(from, Collections.<InvoiceStatus>emptySet()).contains(to);
    }
}
