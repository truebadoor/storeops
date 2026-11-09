package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.fulfillment.domain.Acceptance;
import ru.storeops.core.fulfillment.domain.port.AcceptanceRepository;

@Repository
@Transactional
class AcceptanceRepositoryImpl implements AcceptanceRepository {

    private final AcceptanceJpaRepository jpa;

    AcceptanceRepositoryImpl(AcceptanceJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public Acceptance save(Acceptance acceptance) {
        return jpa.save(AcceptanceEntity.fromDomain(acceptance)).toDomain();
    }

    @Override
    @Transactional(readOnly = true)
    public List<Acceptance> findByWorkOrderId(UUID workOrderId) {
        return jpa.findByWorkOrderIdOrderByDecidedAtAsc(workOrderId).stream()
                .map(AcceptanceEntity::toDomain)
                .toList();
    }
}
