package ru.storeops.core.directory.application.dto;

import java.time.LocalDate;
import java.util.UUID;
import ru.storeops.core.directory.domain.EquipmentKind;

/** Представление оборудования (ответ API). */
public record EquipmentView(
        UUID id,
        UUID storeId,
        String code,
        String name,
        EquipmentKind kind,
        String model,
        String serialNumber,
        String qrCode,
        LocalDate installedAt,
        LocalDate warrantyUntil,
        String status) {
}
