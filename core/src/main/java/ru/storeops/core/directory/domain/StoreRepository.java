package ru.storeops.core.directory.domain;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Порт репозитория магазинов. */
public interface StoreRepository {

    Store save(Store store);

    Optional<Store> findById(UUID id);

    boolean existsByNetworkAndCode(UUID networkId, String code, UUID excludeId);

    PageSlice<Store> search(StoreCriteria criteria, PageRequest pageRequest);

    /** Количество магазинов сети в статусе ACTIVE (правило архивации сети). */
    long countActiveByNetwork(UUID networkId);

    /** Количество магазинов зоны в статусе ACTIVE (правило архивации зоны). */
    long countActiveByServiceZone(UUID serviceZoneId);
}
