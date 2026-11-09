package ru.storeops.core.directory.application.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.util.UUID;
import ru.storeops.core.directory.domain.EquipmentKind;

/** Тело POST/PATCH /api/equipment. */
public record EquipmentUpsert(
        @NotNull UUID storeId,
        @NotBlank @Size(max = 64) String code,
        @NotBlank String name,
        @NotNull EquipmentKind kind,
        @Size(max = 128) String model,
        @Size(max = 128) String serialNumber,
        @Size(max = 128) String qrCode,
        LocalDate installedAt,
        LocalDate warrantyUntil) {
}
