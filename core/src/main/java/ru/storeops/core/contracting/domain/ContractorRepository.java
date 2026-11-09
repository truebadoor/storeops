package ru.storeops.core.contracting.domain;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Порт репозитория подрядчиков. */
public interface ContractorRepository {

    Contractor save(Contractor contractor);

    Optional<Contractor> findById(UUID id);

    boolean existsByInn(String inn, UUID excludeId);

    PageSlice<Contractor> search(ContractorCriteria criteria, PageRequest pageRequest);

    /** Подрядчики с активным договором, покрывающим зону/сеть (для фильтров списка). */
    java.util.List<UUID> findContractorIdsWithActiveContract(UUID networkId, UUID zoneId);
}
