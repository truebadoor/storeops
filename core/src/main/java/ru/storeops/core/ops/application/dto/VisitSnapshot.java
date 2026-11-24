package ru.storeops.core.ops.application.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Визит техника для API (OpenAPI VisitView; агрегат fulfillment-контекста). */
public record VisitSnapshot(
        UUID id,
        UUID workOrderId,
        UUID technicianId,
        String clientOperationId,
        String coordinateSource,
        Instant checkinAt,
        Instant checkoutAt,
        Double latitude,
        Double longitude,
        boolean geofenceOk,
        Integer distanceM,
        List<Map<String, Object>> checklistResult,
        String status,
        List<AttachmentSnapshot> attachments) {
}
