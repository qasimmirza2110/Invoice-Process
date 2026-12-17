package com.actify.invoice.queue;

import com.actify.invoice.config.GeminiConfig;
import com.actify.invoice.dto.LlmExtractionResponse;
import com.actify.invoice.entity.GeminiCallAttempt.Outcome;
import com.actify.invoice.exception.InvoiceExtractionException;
import com.actify.invoice.llm.LlmInvoiceExtractor;
import com.actify.invoice.quota.FailureClassifier;
import com.actify.invoice.quota.GeminiQuotaGuard;
import com.actify.invoice.quota.QuotaSettings;
import com.actify.invoice.queue.ExtractionJobService.ClaimedJob;
import com.actify.invoice.storage.InvoiceDocumentStorage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.lang.management.ManagementFactory;
import java.time.LocalDateTime;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Processes one ready PDF per poll. A rate limit puts the job back in the queue without using a
 * retry.
 */
@Component
public class ExtractionWorker {

    private static final Logger log = LoggerFactory.getLogger(ExtractionWorker.class);

    static final long BASE_BACKOFF_SECONDS = 30;
    static final long MAX_BACKOFF_SECONDS = 15 * 60;
    static final long MAX_PROVIDER_WAIT_SECONDS = 60 * 60;

    private final ExtractionJobService jobService;
    private final ExtractionOutcomeService outcomes;
    private final InvoiceDocumentStorage documentStorage;
    private final LlmInvoiceExtractor extractor;
    private final GeminiQuotaGuard quotaGuard;
    private final QuotaSettings quotaSettings;
    private final GeminiConfig geminiConfig;
    private final String workerName = "worker-" + ManagementFactory.getRuntimeMXBean().getName();
    private boolean warnedNotConfigured;
    private LocalDateTime nextPoll = LocalDateTime.MIN;
    private LocalDateTime nextRecovery = LocalDateTime.MIN;
    /** Exception class and time of the last failed poll (no message: it could carry details), or null. */
    private volatile String lastIterationError;
    /** Error code of the last failed extraction (e.g. HTTP_429, INVALID_RESPONSE) and when - never a message. */
    private volatile String lastExtractionError;

    public ExtractionWorker(ExtractionJobService jobService, ExtractionOutcomeService outcomes,
                            InvoiceDocumentStorage documentStorage, LlmInvoiceExtractor extractor,
                            GeminiQuotaGuard quotaGuard, QuotaSettings quotaSettings, GeminiConfig geminiConfig) {
        this.jobService = jobService;
        this.outcomes = outcomes;
        this.documentStorage = documentStorage;
        this.extractor = extractor;
        this.quotaGuard = quotaGuard;
        this.quotaSettings = quotaSettings;
        this.geminiConfig = geminiConfig;
    }

    /**
     * Startup (including a Render wake-up): recover what a previous process left behind and report the waiting queue.
     * The scheduled poll() then resumes processing on its own - no invoice id is ever configured.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void onStartup() {
        if (!isRunning()) {
            return;
        }
        try {
            quotaGuard.recoverInFlight();
            int recovered = jobService.recoverStaleClaims();
            log.info("event=queue_startup eligibleNow={} deferred={} held={} recoveredClaims={}",
                    jobService.countEligibleNow(), jobService.countDeferred(),
                    jobService.countHeld(), recovered);
        } catch (RuntimeException e) {
            lastIterationError = e.getClass().getSimpleName() + " at " + LocalDateTime.now();
            log.error("Extraction worker startup recovery failed", e);
        }
    }

    @Scheduled(fixedDelayString = "${invoice.worker.poll-interval-ms:2000}",
            initialDelayString = "${invoice.worker.initial-delay-ms:10000}")
    public void poll() {
        if (!isRunning()) {
            return;
        }
        LocalDateTime now = LocalDateTime.now();
        if (now.isBefore(nextPoll)) {
            return;
        }
        try {
            // Keep the small Neon pool free between jobs and avoid rechecking a known pause every second.
            if (!now.isBefore(nextRecovery)) {
                quotaGuard.recoverInFlight();
                jobService.recoverStaleClaims();
                nextRecovery = now.plusMinutes(1);
            }
            if (!processNextJob()) {
                LocalDateTime resume = jobService.getLastQuotaNotBefore();
                nextPoll = resume == null ? now.plusSeconds(10) : resume;
            }
            lastIterationError = null;
        } catch (RuntimeException e) {
            // Never let one bad job stop the scheduler thread.
            lastIterationError = e.getClass().getSimpleName() + " at " + LocalDateTime.now();
            log.error("Extraction worker iteration failed", e);
        }
    }

    public boolean isRunning() {
        if (!hasApiKey()) {
            warnOnce("GEMINI_API_KEY is not set");
            return false;
        }
        if (!quotaSettings.isConfigured()) {
            warnOnce(quotaSettings.getProblem());
            return false;
        }
        return true;
    }

    private void warnOnce(String reason) {
        if (!warnedNotConfigured) {
            log.warn("Extraction worker is idle: {}", reason);
            warnedNotConfigured = true;
        }
    }

    /** Non-null while the last poll failed with an unexpected error (exception class and time only). */
    public String getLastIterationError() {
        return lastIterationError;
    }

    /** Error code and time of the last failed extraction, or null (never a provider message or invoice content). */
    public String getLastExtractionError() {
        return lastExtractionError;
    }

    /** Presence only - the key itself is never returned or logged. */
    public boolean hasApiKey() {
        return StringUtils.hasText(geminiConfig.getApiKey());
    }

    /** @return true when a job was processed (success or failure), false when quota or the queue said "not now" */
    public boolean processNextJob() {
        ClaimedJob job = jobService.claimNext(workerName);
        if (job == null) {
            return false;
        }
        long start = System.nanoTime();
        String result = "UNEXPECTED_ERROR";
        try {
            // Last check immediately before the PDF leaves the server (the batch policy is immutable; this guards against bugs).
            if (!jobService.allowsExtraction(job.getInvoiceId())) {
                result = "BATCH_HELD";
                log.error("Invoice {} was placed on hold after the claim; it is not sent", job.getInvoiceId());
                quotaGuard.complete(job.getGeminiAttemptId(), Outcome.PERMANENT_ERROR, null, result, null,
                        elapsedMillis(start));
                outcomes.markFailed(job.getInvoiceId(), result, "Not sent to Gemini: the batch is on hold.",
                        null, elapsedMillis(start));
                return true;
            }
            byte[] pdf = documentStorage.read(job.getDocumentId(), job.getSha256());
            LlmExtractionResponse response = extractor.extract(pdf);
            quotaGuard.complete(job.getGeminiAttemptId(), Outcome.SUCCESS, 200, null, response.getTokenUsage(), elapsedMillis(start));
            outcomes.storeForReview(job.getInvoiceId(), response, elapsedMillis(start));
            result = "SUCCESS";
        } catch (InvoiceExtractionException e) {
            result = FailureClassifier.errorCode(e);
            handleProviderFailure(job, e, elapsedMillis(start));
        } catch (RuntimeException e) {
            log.error("Unexpected error while extracting invoice {} ({})", job.getInvoiceId(), e.getClass().getSimpleName());
            quotaGuard.complete(job.getGeminiAttemptId(), Outcome.PERMANENT_ERROR, null, "UNEXPECTED_ERROR", null,
                    elapsedMillis(start));
            outcomes.markFailed(job.getInvoiceId(), "UNEXPECTED_ERROR", "Unexpected error during processing", null,
                    elapsedMillis(start));
        } finally {
            if (!"SUCCESS".equals(result)) {
                lastExtractionError = result + " (invoice " + job.getInvoiceId() + ") at " + LocalDateTime.now();
            }
            // One line per Gemini call: ids, classified result and time only - never the key or invoice content.
            log.info("event=extraction_attempt invoiceId={} attempt={} geminiAttemptId={} result={} elapsedMs={}",
                    job.getInvoiceId(), job.getAttemptNumber(), job.getGeminiAttemptId(), result,
                    elapsedMillis(start));
        }
        return true;
    }

    private void handleProviderFailure(ClaimedJob job, InvoiceExtractionException e, long durationMs) {
        String code = FailureClassifier.errorCode(e);
        FailureClassifier.Decision decision = FailureClassifier.classify(e);
        if (decision == FailureClassifier.Decision.WAIT_FOR_DAILY_RESET) {
            quotaGuard.complete(job.getGeminiAttemptId(), Outcome.DAILY_QUOTA, e.getHttpStatus(), code, e.getTokenUsage(), durationMs);
            outcomes.waitForDailyReset(job.getInvoiceId(), code, quotaGuard.nextDailyReset().plusMinutes(1),
                    e.getTokenUsage(), durationMs);
        } else if (decision == FailureClassifier.Decision.RETRY && Integer.valueOf(429).equals(e.getHttpStatus())) {
            // A busy free-tier minute must not turn invoices into FAILED: back to the queue, attempt not used up.
            quotaGuard.complete(job.getGeminiAttemptId(), Outcome.RETRYABLE_ERROR, e.getHttpStatus(), code, e.getTokenUsage(), durationMs);
            LocalDateTime next = LocalDateTime.now().plusSeconds(rateLimitDelaySeconds(e.getRetryAfterSeconds()));
            log.warn("event=rate_limited invoiceId={} code={} deferredUntil={}", job.getInvoiceId(), code, next);
            outcomes.deferForRateLimit(job.getInvoiceId(), code, next, e.getTokenUsage(), durationMs);
        } else if (decision == FailureClassifier.Decision.RETRY && job.hasAttemptsLeftAfterThis()) {
            quotaGuard.complete(job.getGeminiAttemptId(), Outcome.RETRYABLE_ERROR, e.getHttpStatus(), code, e.getTokenUsage(), durationMs);
            LocalDateTime next = LocalDateTime.now().plusSeconds(retryDelaySeconds(job.getAttemptNumber(),
                    ThreadLocalRandom.current().nextDouble(), e.getRetryAfterSeconds()));
            outcomes.scheduleRetry(job.getInvoiceId(), code, e.getMessage(), next, e.getTokenUsage(), durationMs);
        } else {
            quotaGuard.complete(job.getGeminiAttemptId(),
                    decision == FailureClassifier.Decision.RETRY ? Outcome.RETRYABLE_ERROR : Outcome.PERMANENT_ERROR,
                    e.getHttpStatus(), code, e.getTokenUsage(), durationMs);
            String message = decision == FailureClassifier.Decision.RETRY
                    ? e.getMessage() + " (gave up after " + job.getAttemptNumber() + " attempts)"
                    : e.getMessage();
            outcomes.markFailed(job.getInvoiceId(), code, message, e.getTokenUsage(), durationMs);
        }
    }

    /**
     * 30 s, 2 min, 8 min, ... (x4 per attempt), capped at 15 min, with +-20 % jitter so retries of many
     * jobs do not all fire in the same second.
     *
     * @param random a value in [0, 1) - a parameter so tests can check the exact bounds
     */
    static long backoffSeconds(int attemptNumber, double random) {
        double base = BASE_BACKOFF_SECONDS * Math.pow(4, Math.max(0, attemptNumber - 1));
        double capped = Math.min(base, MAX_BACKOFF_SECONDS);
        double jitter = 0.8 + 0.4 * random;
        return Math.max(1, Math.round(capped * jitter));
    }

    /**
     * Our own back-off, but never shorter than the wait the provider asked for (Retry-After / RetryInfo). The provider's
     * hint is capped at MAX_PROVIDER_WAIT_SECONDS so one odd value cannot park a job for a day; a daily-quota 429 is
     * handled separately (wait for the reset) and never comes here.
     */
    static long retryDelaySeconds(int attemptNumber, double random, Long providerRetryAfterSeconds) {
        long ours = backoffSeconds(attemptNumber, random);
        if (providerRetryAfterSeconds == null || providerRetryAfterSeconds <= 0) {
            return ours;
        }
        return Math.max(ours, Math.min(providerRetryAfterSeconds, MAX_PROVIDER_WAIT_SECONDS));
    }

    /**
     * Per-minute 429: wait at least the guard's cool-down, longer when the provider asked for it (capped at
     * MAX_PROVIDER_WAIT_SECONDS like any provider hint).
     */
    static long rateLimitDelaySeconds(Long providerRetryAfterSeconds) {
        long wait = GeminiQuotaGuard.RATE_LIMIT_COOLDOWN_SECONDS;
        if (providerRetryAfterSeconds != null && providerRetryAfterSeconds > 0) {
            wait = Math.max(wait, Math.min(providerRetryAfterSeconds, MAX_PROVIDER_WAIT_SECONDS));
        }
        return wait;
    }

    private static long elapsedMillis(long startNanos) {
        return (System.nanoTime() - startNanos) / 1_000_000;
    }
}
