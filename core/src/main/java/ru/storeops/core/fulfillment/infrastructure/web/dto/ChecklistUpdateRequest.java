package ru.storeops.core.fulfillment.infrastructure.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

    /** PUT /api/visits/{visitId}/checklist request. */
    public record ChecklistUpdateRequest(
            @NotEmpty(message = "Чек-лист не может быть пустым")
            List<@Valid Item> items) {

    /** One checklist answer. */
    public record Item(
            @Size(max = 128, message = "id пункта длиннее 128 символов")
            String id,

            @Size(max = 8, message = "answer должен быть OK | FAIL | NA")
            String answer,

            @Size(max = 1000, message = "Комментарий длиннее 1000 символов")
            String comment) {
    }
}
