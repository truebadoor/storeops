package ru.storeops.core.fulfillment.infrastructure.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** POST /api/work-orders/{id}/acceptance request. */
public record AcceptanceRequest(
        @NotBlank(message = "Решение приёмки обязательно (ACCEPTED | REJECTED)")
        String decision,

        @Size(max = 1000, message = "Комментарий длиннее 1000 символов")
        String comment) {
}
