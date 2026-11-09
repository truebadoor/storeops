package ru.storeops.core.fulfillment.infrastructure.web.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;

/** POST /api/visits/{visitId}/parts request. */
public record PartConsumptionRequest(
        @NotBlank(message = "Наименование запчасти обязательно")
        @Size(max = 255, message = "Наименование длиннее 255 символов")
        String name,

        @Size(max = 64, message = "partCode длиннее 64 символов")
        String partCode,

        @NotNull(message = "Количество обязательно")
        @Positive(message = "Количество запчасти должно быть больше нуля")
        BigDecimal quantity,

        @Size(max = 16, message = "Единица измерения длиннее 16 символов")
        String unit,

        @Positive(message = "Цена единицы не может быть отрицательной")
        BigDecimal unitPrice,

        @Size(max = 500, message = "Комментарий длиннее 500 символов")
        String comment) {
}
