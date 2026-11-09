package ru.storeops.core.directory.application.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Представление датчика (ответ API). */
public record SensorView(
        UUID id,
        UUID equipmentId,
        UUID storeId,
        String code,
        String kind,
        String unit,
        BigDecimal minValue,
        BigDecimal maxValue,
        String status) {
}
