package ru.storeops.core.directory.domain;

import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Фильтры списка магазинов. */
public record StoreCriteria(
        UUID networkId,
        UUID zoneId,
        EntityStatus status,
        String q) {
}
