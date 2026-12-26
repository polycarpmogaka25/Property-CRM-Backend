package com.projectx.projectx1.config;

import module java.base;

/**
 * Defines constants and utility methods for business deadlines and policies.
 */
public final class DeadlinePolicy {
    public static final ZoneId NAIROBI = ZoneId.of("Africa/Nairobi");
    public static final Duration VIEWING_CONFIRM_WINDOW = Duration.ofHours(24);
    public static final Duration NO_SHOW_GRACE = Duration.ofMinutes(15);
    public static final Duration HOLD_WINDOW = Duration.ofHours(24);
    public static final Duration OFFER_SIGN_WINDOW = Duration.ofHours(48);
    public static final Duration PAYMENT_QUERY_AFTER = Duration.ofMinutes(2);
    public static final Duration PAYMENT_RECONCILE_AFTER = Duration.ofMinutes(15);
    public static final Duration APPROVAL_ESCALATION = Duration.ofHours(24);
    public static final Duration REPAIR_ACK_ESCALATION = Duration.ofHours(24);
    public static final Duration REPAIR_VERIFY_ESCALATION = Duration.ofHours(48);
    public static final int NOTICE_DAYS_THRESHOLD = 30;

    private DeadlinePolicy() {
    }

    public static Instant viewingConfirmationDeadline(Instant now, Instant scheduledAt) {
        Instant by24h = now.plus(VIEWING_CONFIRM_WINDOW);
        return by24h.isBefore(scheduledAt) ? by24h : scheduledAt;
    }

    public static boolean isShortNotice(LocalDate moveOutDate) {
        long days = ChronoUnit.DAYS.between(LocalDate.now(NAIROBI), moveOutDate);
        return days < NOTICE_DAYS_THRESHOLD;
    }
}