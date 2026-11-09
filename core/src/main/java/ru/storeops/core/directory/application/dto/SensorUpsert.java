package ru.storeops.core.directory.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/** Тело POST/PATCH /api/sensors. */
public record SensorUpsert(
        @NotNull UUID equipmentId,
        @NotNull UUID storeId,
        @NotBlank @Size(max = 64) String code,
        @NotBlank @Size(max = 64) String kind,
        @Size(max = 16) String unit,
        BigDecimal minValue,
        BigDecimal maxValue) {
}
