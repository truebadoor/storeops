package ru.storeops.core.fulfillment.infrastructure.web.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;

    /** PUT /api/visits/{visitId}/checklist request. */
    public record ChecklistUpdateRequest(
            @NotEmpty(message = "Чек-лист не может быть пустым")
            List<@Valid Item> items) {

    /**
     * One checklist answer: a template item ({@code id} from the work order template) or a free item
     * ({@code label}) — exactly one of the two, by the presence of the template (Visit#checklistProblems).
     */
    public record Item(
            @Size(max = 128, message = "id пункта длиннее 128 символов")
            String id,

            @Size(max = 200, message = "Текст пункта длиннее 200 символов")
            String label,

            @Size(max = 8, message = "answer должен быть OK | FAIL | NA")
            String answer,

            @Size(max = 1000, message = "Комментарий длиннее 1000 символов")
            String comment) {
    }
}
