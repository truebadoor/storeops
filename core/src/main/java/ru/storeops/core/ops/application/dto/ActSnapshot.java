package ru.storeops.core.ops.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Cross-context view of an act (published language of fulfillment, consumed by ops WO detail view). */
public record ActSnapshot(
        UUID id,
        String number,
        BigDecimal amount,
        String currency,
        String status,
        Instant createdAt,
        Instant confirmedAt) {
}
