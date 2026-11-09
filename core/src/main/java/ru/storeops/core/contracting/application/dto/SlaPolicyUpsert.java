package ru.storeops.core.contracting.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.Map;
import ru.storeops.core.contracting.domain.Priority;

/** Тело POST/PATCH /api/sla-policies. */
public record SlaPolicyUpsert(
        @NotBlank @Size(max = 32) String code,
        @NotBlank String name,
        @NotNull Priority priority,
        @NotNull @Positive Long reactionMinutes,
        @NotNull @Positive Long arrivalMinutes,
        @NotNull @Positive Long resolutionMinutes,
        Map<String, Object> workingHours) {
}
