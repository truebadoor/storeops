package ru.storeops.core.ops.infrastructure.persistence;

import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface WoStatusHistoryJpaRepository extends JpaRepository<WoStatusHistoryEntity, Long> {

    List<WoStatusHistoryEntity> findByWorkOrderIdOrderByOccurredAtAscIdAsc(UUID workOrderId);

    long countByWorkOrderId(UUID workOrderId);

    void deleteByWorkOrderId(UUID workOrderId);
}
