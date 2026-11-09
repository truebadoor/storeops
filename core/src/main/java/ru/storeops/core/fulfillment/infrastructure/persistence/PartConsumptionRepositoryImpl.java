package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import ru.storeops.core.fulfillment.domain.PartConsumption;
import ru.storeops.core.fulfillment.domain.port.PartConsumptionRepository;

@Repository
@Transactional
class PartConsumptionRepositoryImpl implements PartConsumptionRepository {

    private final PartConsumptionJpaRepository jpa;

    PartConsumptionRepositoryImpl(PartConsumptionJpaRepository jpa) {
        this.jpa = jpa;
    }

    @Override
    public PartConsumption save(PartConsumption part) {
        return jpa.save(PartConsumptionEntity.fromDomain(part)).toDomain();
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<PartConsumption> findById(UUID id) {
        return jpa.findById(id).map(PartConsumptionEntity::toDomain);
    }

    @Override
    public void deleteById(UUID id) {
        jpa.deleteById(id);
    }
}
