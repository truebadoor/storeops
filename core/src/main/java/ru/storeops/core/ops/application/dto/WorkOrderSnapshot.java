package ru.storeops.core.ops.application.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Read-only cross-context view of a work order (published language of the ops context). */
public record WorkOrderSnapshot(
        UUID id,
        String number,
        UUID networkId,
        UUID storeId,
        UUID equipmentId,
        String origin,               // INCIDENT | PM
        UUID incidentId,
        UUID pmPlanId,
        String title,
        String status,               // WorkOrderStatus name
        String priority,
        UUID slaPolicyId,
        UUID contractorId,
        UUID technicianId,
        Instant reactionDeadline,
        Instant arrivalDeadline,
        Instant resolutionDeadline,
        List<Map<String, Object>> checklistTemplate,
        Instant createdAt) {
}
