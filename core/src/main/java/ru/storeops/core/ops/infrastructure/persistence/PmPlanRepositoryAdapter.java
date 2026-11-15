package ru.storeops.core.ops.infrastructure.persistence;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.ops.domain.PmPlan;
import ru.storeops.core.ops.domain.PmPlanFilter;
import ru.storeops.core.ops.domain.PmPlanKind;
import ru.storeops.core.ops.domain.PmPlanRepository;

/** Адаптер PmPlanRepository: JPA + Specification-фильтры. */
@Repository
@Transactional
class PmPlanRepositoryAdapter implements PmPlanRepository {

    private final PmPlanJpaRepository jpa;

    PmPlanRepositoryAdapter(PmPlanJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PmPlan> findById(UUID id) {
        return jpa.findById(id).map(PmPlanRepositoryAdapter::toDomain);
    }

    @Override
    public PmPlan save(PmPlan plan) {
        PmPlanEntity entity = jpa.findById(plan.id()).orElse(new PmPlanEntity());
        entity.apply(plan.id(), plan.networkId(), plan.name(), plan.kind().name(), plan.equipmentKind(),
                plan.description(), plan.durationHours(), plan.slaPolicyId(), plan.checklistTemplate(),
                plan.isActive(), plan.nextDueAt(), plan.createdBy(), plan.createdAt(), plan.updatedAt());
        jpa.save(entity);
        return plan;
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PmPlan> search(PmPlanFilter filter, Pageable pageable) {
        return jpa.findAll(toSpecification(filter), pageable).map(PmPlanRepositoryAdapter::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PmPlan> findDue(Instant now) {
        return jpa.findDue(now).stream().map(PmPlanRepositoryAdapter::toDomain).toList();
    }

    @Override
    @Transactional(readOnly = true)
    public long countActiveBySlaPolicy(UUID slaPolicyId) {
        return jpa.count((Specification<PmPlanEntity>) (root, query, cb) -> cb.and(
                cb.equal(root.get("slaPolicyId"), slaPolicyId),
                cb.isTrue(root.get("isActive"))));
    }

    static PmPlan toDomain(PmPlanEntity entity) {
        return PmPlan.rehydrate(entity.id(), entity.networkId(), entity.name(),
                Enum.valueOf(PmPlanKind.class, entity.kind()), entity.equipmentKind(), entity.description(),
                entity.durationHours(), entity.slaPolicyId(), entity.checklistTemplate(), entity.isActive(),
                entity.nextDueAt(), entity.createdBy(), entity.createdAt(), entity.updatedAt());
    }

    private static Specification<PmPlanEntity> toSpecification(PmPlanFilter filter) {
        Specification<PmPlanEntity> spec = (root, query, cb) -> cb.conjunction();
        if (filter.networkId() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("networkId"), filter.networkId()));
        }
        if (filter.isActive() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("isActive"), filter.isActive()));
        }
        if (filter.kind() != null) {
            spec = spec.and((root, query, cb) -> cb.equal(root.get("kind"), filter.kind().name()));
        }
        return spec;
    }
}
