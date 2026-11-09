package ru.storeops.core.contracting.domain;

import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Фильтры списка договоров. */
public record ContractCriteria(
        UUID networkId,
        UUID contractorId,
        ContractStatus status) {
}
