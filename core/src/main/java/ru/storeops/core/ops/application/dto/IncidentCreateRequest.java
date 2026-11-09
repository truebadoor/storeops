package ru.storeops.core.ops.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.UUID;

/** Тело POST /api/incidents (source=MANUAL; наряд создаётся автоматически). */
public record IncidentCreateRequest(
        @NotNull UUID storeId,
        UUID equipmentId,
        @NotBlank @Size(max = 64) String category,
        @NotBlank String priority,
        @NotBlank String description) {
}
