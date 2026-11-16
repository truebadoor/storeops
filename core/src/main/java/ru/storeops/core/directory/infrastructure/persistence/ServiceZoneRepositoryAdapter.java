package ru.storeops.core.directory.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.directory.domain.EntityStatus;
import ru.storeops.core.directory.domain.PageSlice;
import ru.storeops.core.directory.domain.ServiceZone;
import ru.storeops.core.directory.domain.ServiceZoneRepository;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.port.ClockPort;

@Component
@Transactional
public class ServiceZoneRepositoryAdapter implements ServiceZoneRepository {

    private final ServiceZoneJpaRepository jpa;
    private final ClockPort clock;

    public ServiceZoneRepositoryAdapter(ServiceZoneJpaRepository jpa, ClockPort clock) {
        this.jpa = jpa;
        this.clock = clock;
    }

    @Override
    public ServiceZone save(ServiceZone zone) {
        var now = clock.now();
        var entity = jpa.findById(zone.id()).orElse(null);
        if (entity == null) {
            jpa.save(new ServiceZoneEntity(zone.id(), zone.name(), zone.description(),
                    zone.status().name(), zone.createdAt(), zone.updatedAt()));
        } else {
            entity.update(zone.name(), zone.description(), now);
            // #141: архивация — часть состояния, как в остальных адаптерах; без этого
            // archive отвечал 200 ARCHIVED, но в БД статус оставался ACTIVE.
            if (zone.status() == EntityStatus.ARCHIVED && !"ARCHIVED".equals(entity.status())) {
                entity.archive(now);
            }
        }
        return zone;
    }

    @Override
    public Optional<ServiceZone> findById(UUID id) {
        return jpa.findById(id).map(ServiceZoneRepositoryAdapter::toDomain);
    }

    @Override
    public PageSlice<ServiceZone> search(EntityStatus status, PageRequest pageRequest) {
        Pageable pageable = Pageables.of(pageRequest);
        Specification<ServiceZoneEntity> spec = status == null
                ? (root, query, cb) -> cb.conjunction()
                : (root, query, cb) -> cb.equal(root.get("status"), status.name());
        Page<ServiceZoneEntity> page = jpa.findAll(spec, pageable);
        return new PageSlice<>(page.getContent().stream().map(ServiceZoneRepositoryAdapter::toDomain).toList(),
                page.getTotalElements());
    }

    static ServiceZone toDomain(ServiceZoneEntity entity) {
        return ServiceZone.rehydrate(entity.id(), entity.name(), entity.description(),
                EntityStatus.valueOf(entity.status()), entity.createdAt(), entity.updatedAt());
    }
}
