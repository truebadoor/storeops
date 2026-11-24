package ru.storeops.core.fulfillment.infrastructure.web.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/** POST /api/work-orders/{id}/check-in request. */
public record CheckInRequest(
        @NotNull(message = "Широта обязательна")
        @DecimalMin(value = "-90", message = "Широта должна быть в диапазоне [-90; 90]")
        @DecimalMax(value = "90", message = "Широта должна быть в диапазоне [-90; 90]")
        Double latitude,

        @NotNull(message = "Долгота обязательна")
        @DecimalMin(value = "-180", message = "Долгота должна быть в диапазоне [-180; 180]")
        @DecimalMax(value = "180", message = "Долгота должна быть в диапазоне [-180; 180]")
        Double longitude,

        @NotBlank(message = "Источник координат обязателен (GPS | MANUAL)")
        @Size(max = 8, message = "source должен быть GPS | MANUAL")
        String source,

        @Size(max = 64, message = "clientOperationId длиннее 64 символов")
        String clientOperationId,

        Double accuracyM) {
}
