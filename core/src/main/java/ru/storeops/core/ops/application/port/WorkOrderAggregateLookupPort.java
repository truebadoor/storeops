package ru.storeops.core.ops.application.port;

import java.util.List;
import java.util.UUID;
import ru.storeops.core.ops.application.dto.AcceptanceSnapshot;
import ru.storeops.core.ops.application.dto.AttachmentSnapshot;
import ru.storeops.core.ops.application.dto.PartConsumptionSnapshot;
import ru.storeops.core.ops.application.dto.VisitSnapshot;

/**
 * Consumer-side port (ops) to the fulfillment context: визиты / запчасти / приёмки /
 * вложения наряда для агрегатного детального вида (GET /api/work-orders/{id},
 * openapi WorkOrderView.{visits,parts,acceptances,attachments}).
 * Implemented by fulfillment.infrastructure; optional in contexts without fulfillment
 * (ObjectProvider) — см. ActLookupPort.
 */
public interface WorkOrderAggregateLookupPort {

    /** По времени check-in; каждый визит несёт свои вложения. */
    List<VisitSnapshot> visits(UUID workOrderId);

    /** По времени записи. */
    List<PartConsumptionSnapshot> parts(UUID workOrderId);

    /** Хронологически по времени решения (история после reopen). */
    List<AcceptanceSnapshot> acceptances(UUID workOrderId);

    /** Все вложения наряда, включая привязанные только к визиту. */
    List<AttachmentSnapshot> attachments(UUID workOrderId);
}
