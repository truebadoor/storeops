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
import ru.storeops.core.directory.domain.Sensor;
import ru.storeops.core.directory.domain.SensorCriteria;
import ru.storeops.core.directory.domain.SensorRepository;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.port.ClockPort;

@Component
@Transactional
public class SensorRepositoryAdapter implements SensorRepository {

    private final SensorJpaRepository jpa;
    private final ClockPort clock;

    public SensorRepositoryAdapter(SensorJpaRepository jpa, ClockPort clock) {
        this.jpa = jpa;
        this.clock = clock;
    }

    @Override
    public Sensor save(Sensor sensor) {
        var now = clock.now();
        var entity = jpa.findById(sensor.id()).orElse(null);
        if (entity == null) {
            jpa.save(new SensorEntity(sensor.id(), sensor.equipmentId(), sensor.storeId(),
                    sensor.code(), sensor.kind(), sensor.unit(), sensor.minValue(), sensor.maxValue(),
                    sensor.status().name(), sensor.createdAt(), sensor.updatedAt()));
        } else {
            entity.update(sensor.equipmentId(), sensor.storeId(), sensor.code(), sensor.kind(),
                    sensor.unit(), sensor.minValue(), sensor.maxValue(), now);
            if (sensor.status() == EntityStatus.ARCHIVED && !"ARCHIVED".equals(entity.status())) {
                entity.archive(now);
            }
        }
        return sensor;
    }

    @Override
    public Optional<Sensor> findById(UUID id) {
        return jpa.findById(id).map(SensorRepositoryAdapter::toDomain);
    }

    @Override
    public boolean existsByEquipmentAndCode(UUID equipmentId, String code, UUID excludeId) {
        return jpa.count((Specification<SensorEntity>) (root, query, cb) -> cb.and(
                        cb.equal(root.get("equipmentId"), equipmentId),
                        cb.equal(root.get("code"), code),
                        excludeId == null ? cb.conjunction() : cb.notEqual(root.get("id"), excludeId))) > 0;
    }

    @Override
    public PageSlice<Sensor> search(SensorCriteria criteria, PageRequest pageRequest) {
        Pageable pageable = Pageables.of(pageRequest);
        List<Specification<SensorEntity>> parts = new ArrayList<>();
        if (criteria.storeId() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("storeId"), criteria.storeId()));
        }
        if (criteria.equipmentId() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("equipmentId"), criteria.equipmentId()));
        }
        if (criteria.networkId() != null) {
            parts.add(StoreScopes.storeIdInNetwork(criteria.networkId()));
        }
        Page<SensorEntity> page = jpa.findAll(Specification.allOf(parts), pageable);
        return new PageSlice<>(page.getContent().stream().map(SensorRepositoryAdapter::toDomain).toList(),
                page.getTotalElements());
    }

    static Sensor toDomain(SensorEntity entity) {
        return Sensor.rehydrate(entity.id(), entity.equipmentId(), entity.storeId(), entity.code(),
                entity.kind(), entity.unit(), entity.minValue(), entity.maxValue(),
                EntityStatus.valueOf(entity.status()), entity.createdAt(), entity.updatedAt());
    }
}
