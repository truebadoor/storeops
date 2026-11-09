package ru.storeops.core.ops.application.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Представление ППР-плана для API (OpenAPI PmPlanView). */
public record PmPlanView(
        UUID id,
        UUID networkId,
        String name,
        String kind,
        String equipmentKind,
        String description,
        int durationHours,
        UUID slaPolicyId,
        List<Map<String, Object>> checklistTemplate,
        boolean isActive,
        Instant nextDueAt,
        UUID createdBy,
        Instant createdAt) {
}
