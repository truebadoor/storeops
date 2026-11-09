package ru.storeops.core.ops.infrastructure.persistence;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

interface WorkOrderJpaRepository
        extends JpaRepository<WorkOrderEntity, UUID>, JpaSpecificationExecutor<WorkOrderEntity> {

    Optional<WorkOrderEntity> findByIncidentId(UUID incidentId);

    Optional<WorkOrderEntity> findByPmPlanIdAndStoreIdAndStatusNotIn(
            UUID pmPlanId, UUID storeId, List<String> statuses);
}
