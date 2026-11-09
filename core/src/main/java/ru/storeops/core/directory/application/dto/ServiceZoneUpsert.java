package ru.storeops.core.directory.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** Тело POST/PATCH /api/service-zones. */
public record ServiceZoneUpsert(
        @NotBlank String name,
        @Size(max = 500) String description) {
}
