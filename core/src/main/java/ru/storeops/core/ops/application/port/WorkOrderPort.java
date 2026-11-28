package ru.storeops.core.ops.application.port;

import java.util.UUID;
import ru.storeops.core.ops.application.dto.WorkOrderSnapshot;

/**
 * Port to the ops context for neighboring contexts (fulfillment, flow).
 * Implemented by ops.application.WorkOrderService.
 */
public interface WorkOrderPort {

    /** Snapshot for views/scoping; throws NotFoundException if absent. */
    WorkOrderSnapshot snapshot(UUID workOrderId);

    /** Check-in transition EN_ROUTE|REOPENED-после-assign → IN_PROGRESS; validates actor is the assigned technician. */
    void checkIn(UUID workOrderId, UUID technicianId);

    /** Submit transition IN_PROGRESS → SUBMITTED; validates actor; comment goes to status history. */
    void submit(UUID workOrderId, UUID technicianId, String comment);

    /** Accept transition SUBMITTED → ACCEPTED; validates the store director of the WO's store. */
    void accept(UUID workOrderId, UUID actorUserId);

    /** Reject transition SUBMITTED → REOPENED; restarts the resolution SLA clock. */
    void reject(UUID workOrderId, UUID actorUserId, String reason);

    /** SLA breach mark from the flow poller; sets the flag and emits wo.sla_breached side-effects. */
    void markSlaBreached(UUID workOrderId, String timerKind);

    /** SLA escalation from the flow poller; bumps escalated level, emits wo.sla_escalated. */
    void markSlaEscalated(UUID workOrderId, String timerKind, int level);
}
