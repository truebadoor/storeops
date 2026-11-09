package ru.storeops.core.fulfillment.infrastructure.web.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import ru.storeops.core.fulfillment.domain.PartConsumption;

/** Part consumption representation (openapi: PartConsumptionView). */
public record PartConsumptionView(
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

    public static PartConsumptionView from(PartConsumption part) {
        return new PartConsumptionView(part.id(), part.workOrderId(), part.name(), part.partCode(),
                part.quantity(), part.unit(), part.unitPrice(), part.comment(), part.recordedBy(),
                part.createdAt());
    }
}
