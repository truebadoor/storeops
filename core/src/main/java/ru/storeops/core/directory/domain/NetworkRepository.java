package ru.storeops.core.directory.domain;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.shared.application.PageRequest;

/** Порт репозитория торговых сетей. */
public interface NetworkRepository {

    Network save(Network network);

    Optional<Network> findById(UUID id);

    /** Занят ли код сети (с исключением проверяемой записи при обновлении). */
    boolean existsByCode(String code, UUID excludeId);

    /**
     * Поиск сетей. {@code scopedNetworkId} — скоуп пользователя (claim {@code network_id});
     * {@code null} — без скоупа (все сети, удовлетворяющие остальным фильтрам).
     */
    PageSlice<Network> search(EntityStatus status, UUID scopedNetworkId, PageRequest pageRequest);
}
