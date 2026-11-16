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
import ru.storeops.core.directory.domain.Equipment;
import ru.storeops.core.directory.domain.EquipmentCriteria;
import ru.storeops.core.directory.domain.EquipmentRepository;
import ru.storeops.core.directory.domain.EquipmentStatus;
import ru.storeops.core.directory.domain.PageSlice;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.port.ClockPort;

@Component
@Transactional
public class EquipmentRepositoryAdapter implements EquipmentRepository {

    private final EquipmentJpaRepository jpa;
    private final ClockPort clock;

    public EquipmentRepositoryAdapter(EquipmentJpaRepository jpa, ClockPort clock) {
        this.jpa = jpa;
        this.clock = clock;
    }

    @Override
    public Equipment save(Equipment equipment) {
        var now = clock.now();
        var entity = jpa.findById(equipment.id()).orElse(null);
        if (entity == null) {
            jpa.save(new EquipmentEntity(equipment.id(), equipment.storeId(), equipment.code(),
                    equipment.name(), equipment.kind().name(), equipment.model(), equipment.serialNumber(),
                    equipment.qrCode(), equipment.installedAt(), equipment.warrantyUntil(),
                    equipment.status().name(), equipment.createdAt(), equipment.updatedAt()));
        } else {
            entity.update(equipment.storeId(), equipment.code(), equipment.name(), equipment.kind().name(),
                    equipment.model(), equipment.serialNumber(), equipment.qrCode(),
                    equipment.installedAt(), equipment.warrantyUntil(), now);
            if (equipment.status() == EquipmentStatus.ARCHIVED && !"ARCHIVED".equals(entity.status())) {
                entity.archive(now);
            }
        }
        return equipment;
    }

    @Override
    public Optional<Equipment> findById(UUID id) {
        return jpa.findById(id).map(EquipmentRepositoryAdapter::toDomain);
    }

    @Override
    public boolean existsByStoreAndCode(UUID storeId, String code, UUID excludeId) {
        return jpa.count((Specification<EquipmentEntity>) (root, query, cb) -> cb.and(
                        cb.equal(root.get("storeId"), storeId),
                        cb.equal(root.get("code"), code),
                        excludeId == null ? cb.conjunction() : cb.notEqual(root.get("id"), excludeId))) > 0;
    }

    @Override
    public boolean existsByQrCode(String qrCode, UUID excludeId) {
        return jpa.count((Specification<EquipmentEntity>) (root, query, cb) -> cb.and(
                        cb.equal(root.get("qrCode"), qrCode),
                        excludeId == null ? cb.conjunction() : cb.notEqual(root.get("id"), excludeId))) > 0;
    }

    @Override
    public PageSlice<Equipment> search(EquipmentCriteria criteria, PageRequest pageRequest) {
        Pageable pageable = Pageables.of(pageRequest);
        Page<EquipmentEntity> page = jpa.findAll(spec(criteria), pageable);
        return new PageSlice<>(page.getContent().stream().map(EquipmentRepositoryAdapter::toDomain).toList(),
                page.getTotalElements());
    }

    @Override
    public long countActiveByStore(UUID storeId) {
        return jpa.count((Specification<EquipmentEntity>) (root, query, cb) -> cb.and(
                cb.equal(root.get("storeId"), storeId),
                cb.equal(root.get("status"), EquipmentStatus.ACTIVE.name())));
    }

    @Override
    public List<Equipment> archiveAllByStore(UUID storeId, java.time.Instant now) {
        List<EquipmentEntity> toArchive = jpa.findAll((Specification<EquipmentEntity>) (root, query, cb) ->
                cb.and(
                        cb.equal(root.get("storeId"), storeId),
                        root.get("status").in(
                                EquipmentStatus.ACTIVE.name(), EquipmentStatus.UNDER_REPAIR.name())));
        toArchive.forEach(entity -> entity.archive(now));
        return toArchive.stream().map(EquipmentRepositoryAdapter::toDomain).toList();
    }

    static Specification<EquipmentEntity> spec(EquipmentCriteria criteria) {
        List<Specification<EquipmentEntity>> parts = new ArrayList<>();
        if (criteria.storeId() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("storeId"), criteria.storeId()));
        }
        if (criteria.networkId() != null) {
            parts.add(StoreScopes.storeIdInNetwork(criteria.networkId()));
        }
        if (criteria.kind() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("kind"), criteria.kind().name()));
        }
        if (criteria.status() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("status"), criteria.status().name()));
        }
        if (criteria.q() != null && !criteria.q().isBlank()) {
            String like = "%" + criteria.q().toLowerCase() + "%";
            parts.add((root, query, cb) -> cb.or(
                    cb.like(cb.lower(root.get("code")), like),
                    cb.like(cb.lower(root.get("name")), like),
                    cb.like(cb.lower(cb.coalesce(root.get("serialNumber"), "")), like),
                    cb.like(cb.lower(cb.coalesce(root.get("qrCode"), "")), like)));
        }
        return Specification.allOf(parts);
    }

    static Equipment toDomain(EquipmentEntity entity) {
        return Equipment.rehydrate(entity.id(), entity.storeId(), entity.code(), entity.name(),
                ru.storeops.core.directory.domain.EquipmentKind.valueOf(entity.kind()),
                entity.model(), entity.serialNumber(), entity.qrCode(),
                entity.installedAt(), entity.warrantyUntil(),
                EquipmentStatus.valueOf(entity.status()), entity.createdAt(), entity.updatedAt());
    }
}
