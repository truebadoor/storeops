package ru.storeops.core.contracting.infrastructure.persistence;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.contracting.domain.Contract;
import ru.storeops.core.contracting.domain.ContractCriteria;
import ru.storeops.core.contracting.domain.ContractRepository;
import ru.storeops.core.contracting.domain.ContractStatus;
import ru.storeops.core.contracting.domain.PageSlice;
import ru.storeops.core.shared.application.PageRequest;
import ru.storeops.core.shared.application.port.ClockPort;

@Component
@Transactional
public class ContractRepositoryAdapter implements ContractRepository {

    private final ContractJpaRepository contracts;
    private final ContractZoneJpaRepository zones;
    private final ClockPort clock;

    public ContractRepositoryAdapter(ContractJpaRepository contracts, ContractZoneJpaRepository zones,
                                     ClockPort clock) {
        this.contracts = contracts;
        this.zones = zones;
        this.clock = clock;
    }

    @Override
    public Contract save(Contract contract) {
        var now = clock.now();
        var entity = contracts.findById(contract.id()).orElse(null);
        if (entity == null) {
            entity = new ContractEntity(contract.id(), contract.contractorId(), contract.networkId(),
                    contract.number(), contract.validFrom(), contract.validUntil(), contract.status().name(),
                    contract.createdAt(), contract.updatedAt());
            contracts.save(entity);
        } else {
            entity.update(contract.number(), contract.validFrom(), contract.validUntil(), now);
            entity.changeStatus(contract.status().name(), now);
        }
        replaceZones(contract);
        return contract;
    }

    private void replaceZones(Contract contract) {
        zones.deleteByContractId(contract.id());
        for (UUID zoneId : new LinkedHashSet<>(contract.zoneIds())) {
            zones.save(new ContractZoneEntity(contract.id(), zoneId));
        }
        // сброс кэша persistence context, чтобы следующий findById увидел актуальный набор зон
        contracts.flush();
        zones.flush();
    }

    @Override
    public Optional<Contract> findById(UUID id) {
        return contracts.findById(id).map(entity -> toDomain(entity, loadZones(id)));
    }

    @Override
    public boolean existsByNetworkAndNumber(UUID networkId, String number, UUID excludeId) {
        return contracts.count((Specification<ContractEntity>) (root, query, cb) -> cb.and(
                        cb.equal(root.get("networkId"), networkId),
                        cb.equal(root.get("number"), number),
                        excludeId == null ? cb.conjunction() : cb.notEqual(root.get("id"), excludeId))) > 0;
    }

    @Override
    public PageSlice<Contract> search(ContractCriteria criteria, PageRequest pageRequest) {
        Pageable pageable = ContractorRepositoryAdapter.contractingPageable(pageRequest);
        List<Specification<ContractEntity>> parts = new ArrayList<>();
        if (criteria.networkId() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("networkId"), criteria.networkId()));
        }
        if (criteria.contractorId() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("contractorId"), criteria.contractorId()));
        }
        if (criteria.status() != null) {
            parts.add((root, query, cb) -> cb.equal(root.get("status"), criteria.status().name()));
        }
        Page<ContractEntity> page = contracts.findAll(Specification.allOf(parts), pageable);
        return new PageSlice<>(
                page.getContent().stream().map(entity -> toDomain(entity, loadZones(entity.id()))).toList(),
                page.getTotalElements());
    }

    @Override
    public long countNonTerminatedByContractor(UUID contractorId) {
        return contracts.countNonTerminatedByContractor(contractorId);
    }

    private List<UUID> loadZones(UUID contractId) {
        return zones.findByContractId(contractId).stream()
                .map(ContractZoneEntity::serviceZoneId)
                .sorted()
                .toList();
    }

    static Contract toDomain(ContractEntity entity, List<UUID> zoneIds) {
        return Contract.rehydrate(entity.id(), entity.contractorId(), entity.networkId(), entity.number(),
                entity.validFrom(), entity.validUntil(),
                ContractStatus.valueOf(entity.status()), new LinkedHashSet<>(zoneIds),
                entity.createdAt(), entity.updatedAt());
    }
}
