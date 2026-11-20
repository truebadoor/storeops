package ru.storeops.core.ops.application.dto;

import java.time.Instant;
import java.util.UUID;

/** Представление инцидента для API (OpenAPI IncidentView). */
public record IncidentView(
        UUID id,
        UUID networkId,
        UUID storeId,
        UUID equipmentId,
        UUID sensorId,
        String source,
        String category,
        String priority,
        String description,
        String status,
        UUID workOrderId,
        UUID registeredBy,
        String registeredByName,
        Instant registeredAt,
        Instant resolvedAt) {
}
