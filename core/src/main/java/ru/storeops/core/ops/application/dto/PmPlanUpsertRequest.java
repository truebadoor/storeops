package ru.storeops.core.ops.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Тело POST/PATCH /api/pm-plans (OpenAPI PmPlanUpsert). */
public record PmPlanUpsertRequest(
        @NotNull UUID networkId,
        @NotBlank @Size(max = 255) String name,
        @NotBlank String kind,
        String equipmentKind,
        String description,
        Integer durationHours,
        UUID slaPolicyId,
        List<Map<String, Object>> checklistTemplate,
        Instant nextDueAt) {
}
