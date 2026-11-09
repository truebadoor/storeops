package ru.storeops.core.directory.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Component;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.ops.application.port.NetworkStoresLookupPort;

/**
 * Реализация consumer-порта ops {@link NetworkStoresLookupPort} силами directory:
 * идентификаторы АКТИВНЫХ магазинов сети (для генерации нарядов ППР по сети плана).
 * Заменяет coordinator-заглушку JdbcNetworkStoresLookupAdapter.
 */
@Component
public class NetworkStoresLookupAdapter implements NetworkStoresLookupPort {

    private final StoreJpaRepository stores;

    public NetworkStoresLookupAdapter(StoreJpaRepository stores) {
        this.stores = stores;
    }

    @Override
    public List<UUID> findActiveStoreIds(UUID networkId) {
        if (networkId == null) {
            return List.of();
        }
        return stores.findAll((root, query, cb) -> cb.and(
                        cb.equal(root.get("networkId"), networkId),
                        cb.equal(root.get("status"), EntityStatus.ACTIVE.name())))
                .stream()
                .map(StoreEntity::id)
                .toList();
    }
}
