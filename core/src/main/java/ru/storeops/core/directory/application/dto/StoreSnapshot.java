package ru.storeops.core.directory.application.dto;

import java.math.BigDecimal;
import java.util.UUID;

/** Cross-context view of a store (published language of directory). */
public record StoreSnapshot(
        UUID id,
        UUID networkId,
        String code,
        String name,
        String status,
        BigDecimal latitude,
        BigDecimal longitude,
        String timezone) {
}
