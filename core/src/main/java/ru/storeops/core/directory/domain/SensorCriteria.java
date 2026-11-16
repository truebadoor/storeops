package ru.storeops.core.directory.domain;

import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Фильтры списка датчиков. */
public record SensorCriteria(
        UUID storeId,
        UUID equipmentId,
        /** Скоуп сети (claim network_id): датчики только магазинов этой сети; null — без скоупа. */
        UUID networkId) {
}
