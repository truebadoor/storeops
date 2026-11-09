package ru.storeops.core.ops.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.UUID;

/**
 * Тело POST /api/work-orders — ручное создание наряда. origin=INCIDENT требует
 * incidentId существующего инцидента, origin=PM — pmPlanId (см. OpenAPI).
 */
public record WorkOrderCreateRequest(
        @NotNull UUID storeId,
        UUID equipmentId,
        @NotBlank String origin,
        UUID incidentId,
        UUID pmPlanId,
        @NotBlank String title,
        String description,
        @NotBlank String priority,
        UUID slaPolicyId) {
}
