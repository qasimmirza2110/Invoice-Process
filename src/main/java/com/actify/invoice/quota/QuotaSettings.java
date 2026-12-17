package com.actify.invoice.quota;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Converts the configured request limit into a gap between calls. Blank token and daily limits
 * leave those checks to Gemini.
 */
@Component
public class QuotaSettings {

    private final Integer rpm;
    private final Integer tpm;
    private final Integer rpd;
    private final Integer initialTokenEstimate;
    private final double safetyMargin;
    private final boolean evenPacing;
    private final String problem;

    public QuotaSettings(String rpm, String tpm, String rpd, String estimate, double margin) {
        this(rpm, tpm, rpd, estimate, margin, true);
    }

    @Autowired
    public QuotaSettings(@Value("${gemini.limits.rpm:}") String rpm,
                         @Value("${gemini.limits.tpm:}") String tpm,
                         @Value("${gemini.limits.rpd:}") String rpd,
                         @Value("${gemini.limits.initial-token-estimate:}") String initialTokenEstimate,
                         @Value("${gemini.limits.safety-margin:1.0}") double safetyMargin,
                         @Value("${gemini.limits.even-pacing:true}") boolean evenPacing) {
        this.evenPacing = evenPacing;
        StringBuilder problems = new StringBuilder();
        this.rpm = positive("gemini.limits.rpm (GEMINI_LIMIT_RPM)", rpm, problems);
        this.tpm = optional("gemini.limits.tpm (GEMINI_LIMIT_TPM)", tpm, problems);
        this.rpd = optional("gemini.limits.rpd (GEMINI_LIMIT_RPD)", rpd, problems);
        this.initialTokenEstimate = positive("gemini.limits.initial-token-estimate (GEMINI_INITIAL_TOKEN_ESTIMATE)",
                initialTokenEstimate, problems);
        if (!Double.isFinite(safetyMargin) || safetyMargin <= 0 || safetyMargin > 1) {
            problems.append("gemini.limits.safety-margin must be greater than 0 and at most 1. ");
        }
        this.safetyMargin = safetyMargin;
        this.problem = problems.length() == 0 ? null : problems.toString().trim();
    }

    private static Integer optional(String name, String raw, StringBuilder problems) {
        return raw == null || raw.trim().isEmpty() ? null : positive(name, raw, problems);
    }

    private static Integer positive(String name, String raw, StringBuilder problems) {
        if (raw == null || raw.trim().isEmpty()) {
            problems.append(name).append(" is not set. ");
            return null;
        }
        try {
            int value = Integer.parseInt(raw.trim());
            if (value > 0) {
                return value;
            }
        } catch (NumberFormatException ignored) {
            // reported below
        }
        problems.append(name).append(" must be a positive whole number. ");
        return null;
    }

    /** True when every limit is a valid positive number. */
    public boolean isConfigured() {
        return problem == null;
    }

    /** Why the settings are not usable (for the admin dashboard), or null. */
    public String getProblem() {
        return problem;
    }

    public Integer getRpm() { return rpm; }
    public Integer getTpm() { return tpm; }
    public Integer getRpd() { return rpd; }
    public Integer getInitialTokenEstimate() { return initialTokenEstimate; }
    public double getSafetyMargin() { return safetyMargin; }

    /** The share of a limit this app allows itself, rounded down, at least 1. */
    public Integer budget(Integer limit) {
        if (limit == null) return null;
        return Math.max(1, (int) Math.floor(limit * safetyMargin));
    }

    /**
     * Even pacing: the shortest gap between two call STARTS, so the minute budget is spread over the minute instead of
     * being used in one burst. 10 RPM means a six-second gap. 0 when not configured.
     */
    public long minIntervalMillis() {
        return rpm == null || !evenPacing ? 0 : (long) Math.ceil(60_000.0 / budget(rpm));
    }
}
