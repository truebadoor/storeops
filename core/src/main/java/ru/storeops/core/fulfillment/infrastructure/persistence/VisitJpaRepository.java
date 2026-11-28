package ru.storeops.core.fulfillment.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

interface VisitJpaRepository extends JpaRepository<VisitEntity, UUID> {

    Optional<VisitEntity> findByClientOperationId(String clientOperationId);

    boolean existsByWorkOrderIdAndStatus(UUID workOrderId, String status);

    Optional<VisitEntity> findFirstByWorkOrderIdAndTechnicianIdAndStatus(UUID workOrderId,
                                                                        UUID technicianId, String status);

    List<VisitEntity> findByWorkOrderIdAndStatus(UUID workOrderId, String status);
}
