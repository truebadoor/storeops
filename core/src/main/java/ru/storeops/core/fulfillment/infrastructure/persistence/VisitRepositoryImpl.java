package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.fulfillment.domain.Visit;
import ru.storeops.core.fulfillment.domain.VisitStatus;
import ru.storeops.core.fulfillment.domain.port.VisitRepository;
import ru.storeops.core.shared.application.port.ClockPort;

@Repository
@Transactional
class VisitRepositoryImpl implements VisitRepository {

    private final VisitJpaRepository jpa;
    private final ClockPort clock;

    VisitRepositoryImpl(VisitJpaRepository jpa, ClockPort clock) {
        this.jpa = jpa;
        this.clock = clock;
    }

    @Override
    public Visit save(Visit visit) {
        VisitEntity entity = jpa.findById(visit.id())
                .map(existing -> {
                    existing.apply(visit, clock.now());
                    return existing;
                })
                .orElseGet(() -> VisitEntity.fromDomain(visit, clock.now()));
        return jpa.save(entity).toDomain();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Visit> findById(UUID id) {
        return jpa.findById(id).map(VisitEntity::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Visit> findByClientOperationId(String clientOperationId) {
        return jpa.findByClientOperationId(clientOperationId).map(VisitEntity::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsActiveByWorkOrder(UUID workOrderId) {
        return jpa.existsByWorkOrderIdAndStatus(workOrderId, VisitStatus.IN_PROGRESS.name());
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Visit> findActive(UUID workOrderId, UUID technicianId) {
        return jpa.findFirstByWorkOrderIdAndTechnicianIdAndStatus(workOrderId, technicianId,
                        VisitStatus.IN_PROGRESS.name())
                .map(VisitEntity::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Visit> findActiveByWorkOrder(UUID workOrderId) {
        return jpa.findByWorkOrderIdAndStatus(workOrderId, VisitStatus.IN_PROGRESS.name())
                .stream().map(VisitEntity::toDomain).toList();
    }
}
