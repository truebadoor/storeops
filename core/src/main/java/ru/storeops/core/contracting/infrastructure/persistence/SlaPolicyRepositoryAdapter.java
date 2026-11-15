package ru.storeops.core.contracting.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.contracting.domain.EntityStatus;
import ru.storeops.core.contracting.domain.PageSlice;
import ru.storeops.core.contracting.domain.Priority;
import ru.storeops.core.contracting.domain.SlaPolicy;
import ru.storeops.core.contracting.domain.SlaPolicyRepository;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.port.ClockPort;

@Component
@Transactional
public class SlaPolicyRepositoryAdapter implements SlaPolicyRepository {

    private final SlaPolicyJpaRepository jpa;
    private final ClockPort clock;

    public SlaPolicyRepositoryAdapter(SlaPolicyJpaRepository jpa, ClockPort clock) {
        this.jpa = jpa;
        this.clock = clock;
    }

    @Override
    public SlaPolicy save(SlaPolicy policy) {
        var now = clock.now();
        var entity = jpa.findById(policy.id()).orElse(null);
        if (entity == null) {
            jpa.save(new SlaPolicyEntity(policy.id(), policy.code(), policy.name(),
                    policy.priority().name(), (int) policy.reactionMinutes(), (int) policy.arrivalMinutes(),
                    (int) policy.resolutionMinutes(), policy.workingHours(), policy.status().name(),
                    policy.createdAt(), policy.updatedAt()));
        } else {
            entity.update(policy.code(), policy.name(), policy.priority().name(), (int) policy.reactionMinutes(),
                    (int) policy.arrivalMinutes(), (int) policy.resolutionMinutes(), policy.workingHours(),
                    policy.status().name(), now);
        }
        return policy;
    }

    @Override
    public Optional<SlaPolicy> findById(UUID id) {
        return jpa.findById(id).map(SlaPolicyRepositoryAdapter::toDomain);
    }

    @Override
    public boolean existsByCode(String code, UUID excludeId) {
        return jpa.count((Specification<SlaPolicyEntity>) (root, query, cb) -> cb.and(
                cb.equal(root.get("code"), code),
                excludeId == null ? cb.conjunction() : cb.notEqual(root.get("id"), excludeId))) > 0;
    }

    @Override
    public Optional<SlaPolicy> findFirstByPriority(Priority priority) {
        if (priority == null) {
            return Optional.empty();
        }
        return jpa.findFirstByPriorityOrderByCreatedAtAscIdAsc(priority.name())
                .map(SlaPolicyRepositoryAdapter::toDomain);
    }

    @Override
    public PageSlice<SlaPolicy> search(Priority priority, PageRequest pageRequest) {
        Pageable pageable = ContractorRepositoryAdapter.contractingPageable(pageRequest);
        Specification<SlaPolicyEntity> spec = priority == null
                ? (root, query, cb) -> cb.conjunction()
                : (root, query, cb) -> cb.equal(root.get("priority"), priority.name());
        Page<SlaPolicyEntity> page = jpa.findAll(spec, pageable);
        return new PageSlice<>(page.getContent().stream().map(SlaPolicyRepositoryAdapter::toDomain).toList(),
                page.getTotalElements());
    }

    static SlaPolicy toDomain(SlaPolicyEntity entity) {
        return SlaPolicy.rehydrate(entity.id(), entity.code(), entity.name(),
                Priority.valueOf(entity.priority()), entity.reactionMinutes(), entity.arrivalMinutes(),
                entity.resolutionMinutes(),
                entity.workingHours() == null ? null : new java.util.LinkedHashMap<>(entity.workingHours()),
                EntityStatus.valueOf(entity.status()), entity.createdAt(), entity.updatedAt());
    }
}
