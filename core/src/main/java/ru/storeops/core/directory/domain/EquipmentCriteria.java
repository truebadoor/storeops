package ru.storeops.core.directory.domain;

import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Фильтры списка оборудования. */
public record EquipmentCriteria(
        UUID storeId,
        EquipmentKind kind,
        EquipmentStatus status,
        String q) {
}
