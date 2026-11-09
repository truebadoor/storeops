package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface AcceptanceJpaRepository extends JpaRepository<AcceptanceEntity, UUID> {

    List<AcceptanceEntity> findByWorkOrderIdOrderByDecidedAtAsc(UUID workOrderId);
}
