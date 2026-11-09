package ru.storeops.core.directory.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.UUID;

/** Тело POST/PATCH /api/stores. */
public record StoreUpsert(
        @NotNull UUID networkId,
        UUID serviceZoneId,
        @NotBlank @Size(max = 32) String code,
        @NotBlank String name,
        @Size(max = 500) String address,
        BigDecimal latitude,
        BigDecimal longitude,
        @Size(max = 64) String timezone) {
}
