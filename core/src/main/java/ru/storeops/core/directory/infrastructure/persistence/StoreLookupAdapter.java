package ru.storeops.core.directory.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Component;
import ru.storeops.core.directory.application.dto.StoreSnapshot;
import ru.storeops.core.directory.application.port.StoreLookupPort;

/**
 * Реализация published-language порта {@link StoreLookupPort} для соседних контекстов
 * (fulfillment: гео-чек чек-ина, отображение магазинов).
 */
@Component
public class StoreLookupAdapter implements StoreLookupPort {

    private final StoreJpaRepository jpa;

    public StoreLookupAdapter(StoreJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Optional<StoreSnapshot> findById(UUID storeId) {
        return jpa.findById(storeId)
                .map(entity -> new StoreSnapshot(entity.id(), entity.networkId(), entity.code(),
                        entity.name(), entity.status(), entity.latitude(), entity.longitude(),
                        entity.timezone()));
    }
}
