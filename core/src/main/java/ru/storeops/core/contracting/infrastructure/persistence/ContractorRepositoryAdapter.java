package ru.storeops.core.contracting.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.contracting.domain.Contractor;
import ru.storeops.core.contracting.domain.ContractorCriteria;
import ru.storeops.core.contracting.domain.ContractorRepository;
import ru.storeops.core.contracting.domain.EntityStatus;
import ru.storeops.core.contracting.domain.PageSlice;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.port.ClockPort;

@Component
@Transactional
public class ContractorRepositoryAdapter implements ContractorRepository {

    private final ContractorJpaRepository contractors;
    private final ContractJpaRepository contracts;
    private final ClockPort clock;

    public ContractorRepositoryAdapter(ContractorJpaRepository contractors, ContractJpaRepository contracts,
                                       ClockPort clock) {
        this.contractors = contractors;
        this.contracts = contracts;
        this.clock = clock;
    }

    @Override
    public Contractor save(Contractor contractor) {
        var now = clock.now();
        var entity = contractors.findById(contractor.id()).orElse(null);
        if (entity == null) {
            contractors.save(new ContractorEntity(contractor.id(), contractor.name(), contractor.inn(),
                    contractor.phone(), contractor.email(), contractor.contactPerson(),
                    contractor.status().name(), contractor.createdAt(), contractor.updatedAt()));
        } else {
            entity.update(contractor.name(), contractor.inn(), contractor.phone(), contractor.email(),
                    contractor.contactPerson(), now);
            if (contractor.status() == EntityStatus.ARCHIVED && !"ARCHIVED".equals(entity.status())) {
                entity.archive(now);
            }
        }
        return contractor;
    }

    @Override
    public Optional<Contractor> findById(UUID id) {
        return contractors.findById(id).map(ContractorRepositoryAdapter::toDomain);
    }

    @Override
    public boolean existsByInn(String inn, UUID excludeId) {
        return contractors.count((Specification<ContractorEntity>) (root, query, cb) -> cb.and(
                cb.equal(root.get("inn"), inn),
                excludeId == null ? cb.conjunction() : cb.notEqual(root.get("id"), excludeId))) > 0;
    }

    @Override
    public PageSlice<Contractor> search(ContractorCriteria criteria, PageRequest pageRequest) {
        java.util.List<UUID> scopedIds = null;
        if (criteria.networkId() != null || criteria.zoneId() != null) {
            scopedIds = findContractorIdsWithActiveContract(criteria.networkId(), criteria.zoneId());
            if (scopedIds.isEmpty()) {
                return PageSlice.of(java.util.List.of(), 0);
            }
        }
        Pageable pageable = contractingPageable(pageRequest);
        Specification<ContractorEntity> spec = buildSpec(criteria, scopedIds);
        Page<ContractorEntity> page = contractors.findAll(spec, pageable);
        return new PageSlice<>(page.getContent().stream().map(ContractorRepositoryAdapter::toDomain).toList(),
                page.getTotalElements());
    }

    @Override
    public java.util.List<UUID> findContractorIdsWithActiveContract(UUID networkId, UUID zoneId) {
        Specification<ContractEntity> spec = (root, query, cb) -> {
            var predicates = new java.util.ArrayList<jakarta.persistence.criteria.Predicate>();
            predicates.add(cb.equal(root.get("status"), ru.storeops.core.contracting.domain.ContractStatus.ACTIVE.name()));
            if (networkId != null) {
                predicates.add(cb.equal(root.get("networkId"), networkId));
            }
            if (zoneId != null) {
                var sub = query.subquery(UUID.class);
                var zoneRoot = sub.from(ContractZoneEntity.class);
                sub.select(zoneRoot.get("contractId"));
                sub.where(cb.and(
                        cb.equal(zoneRoot.get("serviceZoneId"), zoneId),
                        cb.equal(zoneRoot.get("contractId"), root.get("id"))));
                predicates.add(cb.exists(sub));
            }
            return cb.and(predicates.toArray(new jakarta.persistence.criteria.Predicate[0]));
        };
        return contracts.findAll(spec).stream()
                .map(ContractEntity::contractorId)
                .distinct()
                .toList();
    }

    private Specification<ContractorEntity> buildSpec(ContractorCriteria criteria, java.util.List<UUID> scopedIds) {
        var parts = new java.util.ArrayList<Specification<ContractorEntity>>();
        if (scopedIds != null) {
            parts.add((root, query, cb) -> root.get("id").in(scopedIds));
        }
        if (criteria.status() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("status"), criteria.status().name()));
        }
        return Specification.allOf(parts);
    }

    static Pageable contractingPageable(PageRequest request) {
        if (!request.sort().isEmpty()) {
            return request.toPageable();
        }
        var sort = org.springframework.data.domain.Sort.by(
                org.springframework.data.domain.Sort.Order.asc("createdAt"),
                org.springframework.data.domain.Sort.Order.asc("id"));
        return org.springframework.data.domain.PageRequest.of(request.page(), request.size(), sort);
    }

    static Contractor toDomain(ContractorEntity entity) {
        return Contractor.rehydrate(entity.id(), entity.name(), entity.inn(), entity.phone(),
                entity.email(), entity.contactPerson(),
                ru.storeops.core.contracting.domain.EntityStatus.valueOf(entity.status()),
                entity.createdAt(), entity.updatedAt());
    }
}
