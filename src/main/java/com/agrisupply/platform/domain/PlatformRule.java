package com.agrisupply.platform.domain;

import java.math.BigDecimal;

/**
 * Operating rules (deadlines and limits of the B0–B8 flows) an admin can change without a release. Each has a default, an allowed range,
 * and the text the admin page shows. The frontend reads the current values from /api/public/site.
 */
public enum PlatformRule {
    CONFIRMATION_HOURS("confirmationHours", "Match confirmation window", "h",
            "CONFIRMATION_SLA_HOURS: hours both sides have to confirm a match result, an award or an allocation before it lapses (B3).", 24, 1, 168),
    SESSION_CUTOFF_MINUTES("sessionCutoffMinutes", "Matching session cut-off", "min",
            "MATCHING_SESSION_CUTOFF: orders placed less than this many minutes before a session run wait for the next session (B3.3).", 30, 5, 240),
    TERM_SHEET_REVIEW_HOURS("termSheetReviewHours", "Term sheet review", "h",
            "Hours a side has to complete or review the term sheet before the coordinator is reminded (B4).", 48, 1, 336),
    CONTRACT_SIGNING_DAYS("contractSigningDays", "Contract confirmation", "days",
            "Days both sides have to confirm the contract once the term sheet is agreed (B4).", 3, 1, 30),
    TRANSPORT_PLAN_CONFIRM_HOURS("transportPlanConfirmHours", "Transport plan confirmation", "h",
            "Hours the other side has to confirm or answer a proposed transportation plan (B5).", 24, 1, 168),
    ACCEPTANCE_WINDOW_HOURS("acceptanceWindowHours", "Acceptance window", "h",
            "Hours after arrival the buyer has to record delivery and acceptance (B7).", 24, 1, 168),
    QUANTITY_TOLERANCE_PERCENT("quantityTolerancePercent", "Quantity tolerance", "%",
            "Default shortfall allowed without a recorded discrepancy; the term sheet can change it (B4, B7).", 3, 0, 20),
    DISCREPANCY_RESPONSE_HOURS("discrepancyResponseHours", "Discrepancy response", "h",
            "Hours the supplier has to agree with or dispute an acceptance result (B7).", 48, 1, 336),
    SETTLEMENT_CONFIRM_HOURS("settlementConfirmHours", "Settlement confirmation", "h",
            "Hours both sides have to confirm the settlement amount (B8).", 72, 1, 720),
    PAYMENT_REMINDER_DAYS("paymentReminderDays", "Payment reminder", "days",
            "Days before a payment obligation is due that both sides are reminded (B8).", 2, 0, 30),
    VERIFICATION_TARGET_HOURS("verificationTargetHours", "Verification target", "h",
            "Hours a coordinator aims to take a submitted profile or production area to a decision; older requests are marked overdue in the queue (B0).", 48, 1, 336),
    VERIFICATION_RESUBMIT_WAIT_HOURS("verificationResubmitWaitHours", "Wait after rejection", "h",
            "Hours a rejected profile or production area waits before it can be submitted again as a new review round (B0).", 0, 0, 720),
    MAX_EVIDENCE_FILE_SIZE_MB("maxEvidenceFileSizeMb", "Evidence file size", "MB",
            "MAX_EVIDENCE_FILE_SIZE_MB: largest file accepted as a document or evidence.", 10, 1, 100);

    private final String key;
    private final String label;
    private final String unit;
    private final String description;
    private final BigDecimal defaultValue;
    private final BigDecimal min;
    private final BigDecimal max;

    PlatformRule(String key, String label, String unit, String description, int defaultValue, int min, int max) {
        this.key = key;
        this.label = label;
        this.unit = unit;
        this.description = description;
        this.defaultValue = BigDecimal.valueOf(defaultValue);
        this.min = BigDecimal.valueOf(min);
        this.max = BigDecimal.valueOf(max);
    }

    public static PlatformRule fromKey(String key) {
        for (PlatformRule rule : values()) {
            if (rule.key.equals(key)) {
                return rule;
            }
        }
        return null;
    }

    public boolean allows(BigDecimal value) {
        return value.compareTo(min) >= 0 && value.compareTo(max) <= 0;
    }

    public String getKey() {
        return key;
    }

    public String getLabel() {
        return label;
    }

    public String getUnit() {
        return unit;
    }

    public String getDescription() {
        return description;
    }

    public BigDecimal getDefaultValue() {
        return defaultValue;
    }

    public BigDecimal getMin() {
        return min;
    }

    public BigDecimal getMax() {
        return max;
    }
}
