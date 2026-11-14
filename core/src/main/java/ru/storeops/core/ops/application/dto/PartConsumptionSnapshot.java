package ru.storeops.core.ops.application.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

/** Запчасть наряда для API (OpenAPI PartConsumptionView; агрегат fulfillment-контекста). */
public record PartConsumptionSnapshot(
        UUID id,
        UUID workOrderId,
        String name,
        String partCode,
        BigDecimal quantity,
        String unit,
        BigDecimal unitPrice,
        String comment,
        UUID recordedBy,
        Instant createdAt) {
}
