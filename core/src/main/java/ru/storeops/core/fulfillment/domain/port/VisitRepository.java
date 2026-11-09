package ru.storeops.core.fulfillment.domain.port;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.fulfillment.domain.Visit;

/** Repository port for visits. */
public interface VisitRepository {

    Visit save(Visit visit);

    Optional<Visit> findById(UUID id);

    /** Idempotency lookup by the client operation id. */
    Optional<Visit> findByClientOperationId(String clientOperationId);

    /** True when a check-in visit is still active (IN_PROGRESS) for the work order. */
    boolean existsActiveByWorkOrder(UUID workOrderId);

    /** Active (IN_PROGRESS) visit of the work order by the technician — for submit. */
    Optional<Visit> findActive(UUID workOrderId, UUID technicianId);
}
