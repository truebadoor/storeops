package ru.storeops.core.directory.infrastructure.persistence;

import jakarta.persistence.criteria.Root;
import jakarta.persistence.criteria.Subquery;
import java.util.UUID;
import org.springframework.data.jpa.domain.Specification;

/**
 * Скоуп «storeId ∈ магазины сети networkId» для списков, ссылающихся на магазин
 * (оборудование, датчики). Реализован подзапросом по таблице store, чтобы не
 * материализовать список магазинов сети (issue #151, по образцу #148 для /api/stores).
 *
 * <p>Пересечение скоупа и фильтра storeId (чужой магазин) даёт пустой результат
 * естественно: магазин чужой сети не входит в подзапрос (прецедент #80).
 */
final class StoreScopes {

    private StoreScopes() {
    }

    /** Specification-предикат «строки ссылаются на магазин сети networkId». */
    static <T> Specification<T> storeIdInNetwork(UUID networkId) {
        return (root, query, cb) -> {
            Subquery<UUID> storeIds = query.subquery(UUID.class);
            Root<StoreEntity> store = storeIds.from(StoreEntity.class);
            storeIds.select(store.get("id")).where(cb.equal(store.get("networkId"), networkId));
            return root.get("storeId").in(storeIds);
        };
    }
}