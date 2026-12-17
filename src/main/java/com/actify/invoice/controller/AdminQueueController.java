package com.actify.invoice.controller;

import com.actify.invoice.queue.WorkerStatusService;
import com.actify.invoice.quota.QuotaStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Shows admins why extraction is running or waiting. Only the presence of the API key is reported.
 */
@RestController
public class AdminQueueController {

    private final WorkerStatusService workerStatus;

    public AdminQueueController(WorkerStatusService workerStatus) {
        this.workerStatus = workerStatus;
    }

    @GetMapping("/api/admin/queue/status")
    public Map<String, Object> status() {
        QuotaStatus quota = workerStatus.quota();
        long eligible = workerStatus.eligibleQueuedInvoices();
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("workerEnabled", workerStatus.isWorkerEnabled());
        result.put("workerRunning", workerStatus.isWorkerRunning(quota));
        result.put("geminiMode", "AUTO_QUEUE");
        result.put("geminiKeyConfigured", workerStatus.isGeminiKeyConfigured()); // presence only, never the value
        // DEPRECATED, always []: the invoice-id allowlist was removed. Kept so React screens built against the earlier
        // response (which documented "onlyInvoiceIds": []) do not break on a missing array.
        result.put("onlyInvoiceIds", Collections.emptyList());
        result.put("idleReason", workerStatus.idleReason(quota));
        result.put("quota", quota);
        result.put("workerState", workerStatus.workerState(quota, eligible).name());
        // Active QUEUED invoices that can start now, and those waiting for a later time (back-off / quota deferral).
        result.put("eligibleQueuedInvoices", eligible);
        result.put("deferredQueuedInvoices", workerStatus.deferredQueuedInvoices());
        result.put("resumeAt", workerStatus.resumeAt(quota));
        // Legacy field for batches on hold.
        result.put("queuedWithoutFreeTierConsent", workerStatus.heldQueuedInvoices());
        // Error code + invoice id + time only (e.g. "HTTP_429 (invoice 17) at ..."), never a provider message.
        result.put("lastExtractionError", workerStatus.lastExtractionError());
        return result;
    }
}
