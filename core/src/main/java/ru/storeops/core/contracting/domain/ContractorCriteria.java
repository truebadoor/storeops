package ru.storeops.core.contracting.domain;

import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Фильтры списка подрядчиков. Зона/сеть — через активные договоры. */
public record ContractorCriteria(
        UUID zoneId,
        UUID networkId,
        EntityStatus status) {
}
