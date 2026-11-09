package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.fulfillment.domain.Act;
import ru.storeops.core.fulfillment.domain.port.ActRepository;
import ru.storeops.core.shared.application.port.ClockPort;

@Repository
@Transactional
class ActRepositoryImpl implements ActRepository {

    private final ActJpaRepository jpa;
    private final ClockPort clock;

    ActRepositoryImpl(ActJpaRepository jpa, ClockPort clock) {
        this.jpa = jpa;
        this.clock = clock;
    }

    @Override
    public Act save(Act act) {
        ActEntity entity = jpa.findById(act.id())
                .map(existing -> {
                    existing.apply(act);
                    return existing;
                })
                .orElseGet(() -> ActEntity.fromDomain(act));
        return jpa.save(entity).toDomain();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Act> findById(UUID id) {
        return jpa.findById(id).map(ActEntity::toDomain);
    }

    @Override
    public long nextNumberValue() {
        return jpa.nextNumberValue();
    }

    @Override
    @Transactional(readOnly = true)
    public Page<Act> search(ActFilter filter, Pageable pageable) {
        return jpa.findAll(toSpecification(filter), pageable).map(ActEntity::toDomain);
    }

    private Specification<ActEntity> toSpecification(ActFilter filter) {
        return (root, query, cb) -> {
            List<jakarta.persistence.criteria.Predicate> predicates = new ArrayList<>();
            if (filter.status() != null) {
                predicates.add(cb.equal(root.get("status"), filter.status().name()));
            }
            if (filter.contractorId() != null) {
                predicates.add(cb.equal(root.get("contractorId"), filter.contractorId()));
            }
            if (filter.networkId() != null) {
                predicates.add(cb.equal(root.get("networkId"), filter.networkId()));
            }
            if (filter.storeId() != null) {
                predicates.add(cb.equal(root.get("storeId"), filter.storeId()));
            }
            if (filter.createdFrom() != null) {
                predicates.add(cb.greaterThanOrEqualTo(root.get("createdAt"), filter.createdFrom()));
            }
            if (filter.createdTo() != null) {
                predicates.add(cb.lessThanOrEqualTo(root.get("createdAt"), filter.createdTo()));
            }
            return cb.and(predicates.toArray(jakarta.persistence.criteria.Predicate[]::new));
        };
    }
}
