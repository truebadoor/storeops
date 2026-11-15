package ru.storeops.core.directory.infrastructure.persistence;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.directory.domain.Network;
import ru.storeops.core.directory.domain.NetworkCriteria;
import ru.storeops.core.directory.domain.NetworkRepository;
import ru.storeops.core.directory.domain.PageSlice;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.port.ClockPort;

/**
 * Адаптер репозитория сетей. Дефолтная сортировка — createdAt, id (детерминированные
 * страницы), если клиент не передал sort.
 */
@Component
@Transactional
public class NetworkRepositoryAdapter implements NetworkRepository {

    private final NetworkJpaRepository jpa;
    private final ClockPort clock;

    public NetworkRepositoryAdapter(NetworkJpaRepository jpa, ClockPort clock) {
        this.jpa = jpa;
        this.clock = clock;
    }

    @Override
    public Network save(Network network) {
        Instant now = clock.now();
        NetworkEntity entity = jpa.findById(network.id()).orElse(null);
        if (entity == null) {
            jpa.save(new NetworkEntity(network.id(), network.code(), network.name(),
                    network.status().name(), network.createdAt(), network.updatedAt()));
        } else {
            entity.rename(network.code(), network.name(), now);
            if (network.status() == EntityStatus.ARCHIVED && !"ARCHIVED".equals(entity.status())) {
                entity.archive(now);
            }
        }
        return network;
    }

    @Override
    public Optional<Network> findById(UUID id) {
        return jpa.findById(id).map(NetworkRepositoryAdapter::toDomain);
    }

    @Override
    public boolean existsByCode(String code, UUID excludeId) {
        return jpa.count((root, query, cb) -> cb.and(
                cb.equal(root.get("code"), code),
                excludeId == null ? cb.conjunction() : cb.notEqual(root.get("id"), excludeId))) > 0;
    }

    @Override
    public PageSlice<Network> search(NetworkCriteria criteria, PageRequest pageRequest) {
        Pageable pageable = Pageables.of(pageRequest);
        Page<NetworkEntity> page = jpa.findAll(spec(criteria), pageable);
        return new PageSlice<>(page.getContent().stream().map(NetworkRepositoryAdapter::toDomain).toList(),
                page.getTotalElements());
    }

    static Specification<NetworkEntity> spec(NetworkCriteria criteria) {
        List<Specification<NetworkEntity>> parts = new ArrayList<>();
        if (criteria.status() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("status"), criteria.status().name()));
        }
        if (criteria.scopedNetworkId() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("id"), criteria.scopedNetworkId()));
        }
        if (criteria.q() != null && !criteria.q().isBlank()) {
            String like = "%" + criteria.q().toLowerCase() + "%";
            parts.add((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("code")), like),
                    cb.like(cb.lower(root.get("name")), like)));
        }
        return Specification.allOf(parts);
    }

    static Network toDomain(NetworkEntity entity) {
        return Network.rehydrate(entity.id(), entity.code(), entity.name(),
                EntityStatus.valueOf(entity.status()), entity.createdAt(), entity.updatedAt());
    }
}
