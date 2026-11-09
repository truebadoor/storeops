package ru.storeops.core.fulfillment.infrastructure.web.dto;

import jakarta.validation.constraints.Size;

/** POST /api/work-orders/{id}/submit request (optional comment). */
public record SubmitRequest(
        @Size(max = 2000, message = "Комментарий длиннее 2000 символов")
        String comment) {
}
