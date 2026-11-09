package ru.storeops.core.directory.domain;

import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Фильтры списка датчиков. */
public record SensorCriteria(
        UUID storeId,
        UUID equipmentId) {
}
