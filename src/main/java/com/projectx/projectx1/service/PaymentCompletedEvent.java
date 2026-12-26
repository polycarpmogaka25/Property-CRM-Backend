package com.projectx.projectx1.service;

import java.time.Instant;
import java.util.UUID;

/**
 * Published once a payment attempt transitions to COMPLETED so a receipt can be issued and emailed after commit.
 */
public record PaymentCompletedEvent(UUID paymentAttemptId, Instant transactionTime) {
}
