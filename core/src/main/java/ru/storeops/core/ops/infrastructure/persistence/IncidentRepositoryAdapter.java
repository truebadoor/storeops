package ru.storeops.core.ops.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.ops.domain.Incident;
import ru.storeops.core.ops.domain.IncidentFilter;
import ru.storeops.core.ops.domain.IncidentRepository;
import ru.storeops.core.ops.domain.IncidentSource;
import ru.storeops.core.ops.domain.IncidentStatus;
import ru.storeops.core.ops.domain.Priority;

/** Адаптер IncidentRepository: JPA + Specification-фильтры. */
@Repository
@Transactional
class IncidentRepositoryAdapter implements IncidentRepository {

    private final IncidentJpaRepository jpa;

    IncidentRepositoryAdapter(IncidentJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Incident> findById(UUID id) {
        return jpa.findById(id).map(IncidentRepositoryAdapter::toDomain);
    }

    @Override
    public Incident save(Incident incident) {
        IncidentEntity entity = jpa.findById(incident.id()).orElse(null);
        if (entity == null) {
            jpa.save(toEntity(incident));
        } else {
            jpa.save(copyState(incident, entity));
        }
        return incident;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Incident> search(IncidentFilter filter, Pageable pageable) {
        return jpa.findAll(toSpecification(filter), pageable).map(IncidentRepositoryAdapter::toDomain);
    }

    static IncidentEntity toEntity(Incident incident) {
        IncidentEntity entity = new IncidentEntity();
        return copyState(incident, entity);
    }

    private static IncidentEntity copyState(Incident incident, IncidentEntity entity) {
        setIds(entity, incident);
        entity.setAll(incident.source().name(), incident.category(), incident.priority().name(),
                incident.description(), incident.status().name(), incident.registeredBy(),
                incident.registeredAt(), incident.resolvedAt(), incident.createdAt(), incident.updatedAt());
        return entity;
    }

    private static void setIds(IncidentEntity entity, Incident incident) {
        entity.setIdentity(incident.id(), incident.networkId(), incident.storeId(),
                incident.equipmentId(), incident.sensorId());
    }

    static Incident toDomain(IncidentEntity entity) {
        return Incident.rehydrate(entity.id(), entity.networkId(), entity.storeId(), entity.equipmentId(),
                entity.sensorId(), Enum.valueOf(IncidentSource.class, entity.source()), entity.category(),
                Enum.valueOf(Priority.class, entity.priority()), entity.description(),
                Enum.valueOf(IncidentStatus.class, entity.status()), entity.registeredBy(),
                entity.registeredAt(), entity.resolvedAt(), entity.createdAt(), entity.updatedAt());
    }

    private static Specification<IncidentEntity> toSpecification(IncidentFilter filter) {
        Specification<IncidentEntity> spec = (root, query, cb) -> cb.conjunction();
        if (filter.networkId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("networkId"), filter.networkId()));
        }
        if (filter.storeId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("storeId"), filter.storeId()));
        }
        if (filter.status() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("status"), filter.status().name()));
        }
        if (filter.priority() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("priority"), filter.priority().name()));
        }
        if (filter.q() != null && !filter.q().isBlank()) {
            String like = "%" + filter.q().toLowerCase() + "%";
            spec = spec.and((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("category")), like),
                    cb.like(cb.lower(root.get("description")), like)));
        }
        return spec;
    }
}
