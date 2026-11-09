package ru.storeops.core.directory.application.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Представление магазина (ответ API). */
public record StoreView(
        UUID id,
        UUID networkId,
        UUID serviceZoneId,
        String code,
        String name,
        String address,
        BigDecimal latitude,
        BigDecimal longitude,
        String timezone,
        String status) {
}
