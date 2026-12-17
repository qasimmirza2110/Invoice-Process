package com.actify.invoice.dashboard;

import com.actify.invoice.versioning.FieldChange;

import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Counts changes from the original extraction to the submitted version. Each added or removed line
 * counts as five fields. This measures editing activity.
 */
public final class CorrectionStats {

    static final int HEADER_FIELDS = 12;
    static final int FIELDS_PER_ITEM = 5;

    private long submissions;
    private long fieldsCompared;
    private long fieldsChanged;
    private final Map<String, Long> changesByField = new TreeMap<>();

    /** Adds one submission: the diff between V1 (the extraction) and the submitted version. */
    public void add(List<FieldChange> changes, int itemsInV1, int itemsInSubmitted) {
        submissions++;
        fieldsCompared += HEADER_FIELDS + (long) FIELDS_PER_ITEM * Math.max(itemsInV1, itemsInSubmitted);
        for (FieldChange change : changes) {
            boolean wholeItem = FieldChange.ADDED.equals(change.getChangeType()) || FieldChange.REMOVED.equals(change.getChangeType());
            fieldsChanged += wholeItem ? FIELDS_PER_ITEM : 1;
            changesByField.merge(groupName(change), 1L, Long::sum);
        }
    }

    /** "items[3].quantity" -> "items[].quantity", so all line items of one kind are counted together. */
    static String groupName(FieldChange change) {
        String field = change.getField().replaceAll("items\\[\\d+]", "items[]");
        if (FieldChange.ADDED.equals(change.getChangeType())) {
            return field + " (line added)";
        }
        if (FieldChange.REMOVED.equals(change.getChangeType())) {
            return field + " (line removed)";
        }
        return field;
    }

    public long getSubmissions() { return submissions; }
    public long getFieldsCompared() { return fieldsCompared; }
    public long getFieldsChanged() { return fieldsChanged; }
    public Map<String, Long> getChangesByField() { return changesByField; }

    /** null when nothing was submitted in the period (no denominator - no number is shown). */
    public Double getRate() {
        return fieldsCompared == 0 ? null : (double) fieldsChanged / fieldsCompared;
    }
}
