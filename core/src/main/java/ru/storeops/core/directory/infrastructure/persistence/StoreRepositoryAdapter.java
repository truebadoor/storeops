package ru.storeops.core.directory.infrastructure.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.directory.domain.PageSlice;
import ru.storeops.core.directory.domain.Store;
import ru.storeops.core.directory.domain.StoreCriteria;
import ru.storeops.core.directory.domain.StoreRepository;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.port.ClockPort;

@Component
@Transactional
public class StoreRepositoryAdapter implements StoreRepository {

    private final StoreJpaRepository jpa;
    private final ClockPort clock;

    public StoreRepositoryAdapter(StoreJpaRepository jpa, ClockPort clock) {
        this.jpa = jpa;
        this.clock = clock;
    }

    @Override
    public Store save(Store store) {
        var now = clock.now();
        var entity = jpa.findById(store.id()).orElse(null);
        if (entity == null) {
            jpa.save(new StoreEntity(store.id(), store.networkId(), store.serviceZoneId(),
                    store.code(), store.name(), store.address(), store.latitude(), store.longitude(),
                    store.timezone(), store.status().name(), store.createdAt(), store.updatedAt()));
        } else {
            entity.update(store.networkId(), store.serviceZoneId(), store.code(), store.name(),
                    store.address(), store.latitude(), store.longitude(), store.timezone(), now);
            if (store.status() == EntityStatus.ARCHIVED && !"ARCHIVED".equals(entity.status())) {
                entity.archive(now);
            }
        }
        return store;
    }

    @Override
    public Optional<Store> findById(UUID id) {
        return jpa.findById(id).map(StoreRepositoryAdapter::toDomain);
    }

    @Override
    public boolean existsByNetworkAndCode(UUID networkId, String code, UUID excludeId) {
        return jpa.count((Specification<StoreEntity>) (root, query, cb) -> cb.and(
                        cb.equal(root.get("networkId"), networkId),
                        cb.equal(root.get("code"), code),
                        excludeId == null ? cb.conjunction() : cb.notEqual(root.get("id"), excludeId))) > 0;
    }

    @Override
    public PageSlice<Store> search(StoreCriteria criteria, PageRequest pageRequest) {
        Pageable pageable = Pageables.of(pageRequest);
        Page<StoreEntity> page = jpa.findAll(spec(criteria), pageable);
        return new PageSlice<>(page.getContent().stream().map(StoreRepositoryAdapter::toDomain).toList(),
                page.getTotalElements());
    }

    @Override
    public long countActiveByNetwork(UUID networkId) {
        return jpa.count((Specification<StoreEntity>) (root, query, cb) -> cb.and(
                cb.equal(root.get("networkId"), networkId),
                cb.equal(root.get("status"), EntityStatus.ACTIVE.name())));
    }

    @Override
    public long countActiveByServiceZone(UUID serviceZoneId) {
        return jpa.count((Specification<StoreEntity>) (root, query, cb) -> cb.and(
                cb.equal(root.get("serviceZoneId"), serviceZoneId),
                cb.equal(root.get("status"), EntityStatus.ACTIVE.name())));
    }

    static Specification<StoreEntity> spec(StoreCriteria criteria) {
        List<Specification<StoreEntity>> parts = new ArrayList<>();
        if (criteria.networkId() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("networkId"), criteria.networkId()));
        }
        if (criteria.zoneId() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("serviceZoneId"), criteria.zoneId()));
        }
        if (criteria.status() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("status"), criteria.status().name()));
        }
        if (criteria.q() != null && !criteria.q().isBlank()) {
            String like = "%" + criteria.q().toLowerCase() + "%";
            parts.add((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("code")), like),
                    cb.like(cb.lower(root.get("name")), like),
                    cb.like(cb.lower(cb.coalesce(root.get("address"), "")), like)));
        }
        return Specification.allOf(parts);
    }

    static Store toDomain(StoreEntity entity) {
        return Store.rehydrate(entity.id(), entity.networkId(), entity.serviceZoneId(), entity.code(),
                entity.name(), entity.address(), entity.latitude(), entity.longitude(), entity.timezone(),
                EntityStatus.valueOf(entity.status()), entity.createdAt(), entity.updatedAt());
    }
}
