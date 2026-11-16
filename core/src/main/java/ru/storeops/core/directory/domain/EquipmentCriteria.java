package ru.storeops.core.directory.domain;

import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Фильтры списка оборудования. */
public record EquipmentCriteria(
        UUID storeId,
        EquipmentKind kind,
        EquipmentStatus status,
        String q,
        /** Скоуп сети (claim network_id): оборудование только магазинов этой сети; null — без скоупа. */
        UUID networkId) {
}
