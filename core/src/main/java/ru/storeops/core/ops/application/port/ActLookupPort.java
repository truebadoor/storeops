package ru.storeops.core.ops.application.port;

import java.util.Optional;
import java.util.UUID;
import ru.storeops.core.ops.application.dto.ActSnapshot;

/**
 * Consumer-side port (ops) to the fulfillment context: the act attached to a work order,
 * for the aggregate detail view (GET /api/work-orders/{id}, openapi WorkOrderView.act).
 * Implemented by fulfillment.infrastructure; optional in contexts without fulfillment
 * (ObjectProvider) — e.g. ops-only test contexts.
 */
public interface ActLookupPort {

    Optional<ActSnapshot> findByWorkOrderId(UUID workOrderId);
}
