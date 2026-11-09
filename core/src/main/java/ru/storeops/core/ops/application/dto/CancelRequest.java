package ru.storeops.core.ops.application.dto;

import jakarta.validation.constraints.NotBlank;

/** Тело POST /api/work-orders/{id}/cancel и /api/incidents/{id}/cancel. */
public record CancelRequest(@NotBlank String reason) {
}
