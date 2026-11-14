package ru.storeops.core.ops.application.port;

import java.util.List;
import java.util.UUID;
import ru.storeops.core.ops.application.dto.SlaTimerSnapshot;

/**
 * Consumer-side port (ops) to the flow context: SLA-таймеры наряда для агрегатного
 * детального вида (GET /api/work-orders/{id}, openapi WorkOrderView.slaTimers).
 * Implemented by flow.infrastructure; optional in contexts without flow
 * (ObjectProvider) — см. ActLookupPort.
 */
public interface SlaTimerLookupPort {

    List<SlaTimerSnapshot> findByWorkOrderId(UUID workOrderId);
}
