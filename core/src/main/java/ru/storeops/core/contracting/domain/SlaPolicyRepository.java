package ru.storeops.core.contracting.domain;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Порт репозитория SLA-политик. */
public interface SlaPolicyRepository {

    SlaPolicy save(SlaPolicy policy);

    Optional<SlaPolicy> findById(UUID id);

    boolean existsByCode(String code, UUID excludeId);

    Optional<SlaPolicy> findFirstByPriority(Priority priority);

    PageSlice<SlaPolicy> search(Priority priority, PageRequest pageRequest);
}
