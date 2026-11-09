package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface PartConsumptionJpaRepository extends JpaRepository<PartConsumptionEntity, UUID> {
}
