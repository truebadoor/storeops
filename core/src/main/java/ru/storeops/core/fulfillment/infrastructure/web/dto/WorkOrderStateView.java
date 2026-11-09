package ru.storeops.core.fulfillment.infrastructure.web.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ru.storeops.core.ops.application.dto.WorkOrderSnapshot;

/**
 * Work order state returned by fulfillment transitions (submit / acceptance). Полный
 * WorkOrderView (history, timers, коллекции) отдаёт GET /api/work-orders/{id} ops-контекста;
 * здесь — подмножество полей из WorkOrderSnapshot (отклонение от openapi-контракта,
 * зафиксировано в отчёте D).
 */
public record WorkOrderStateView(
        UUID id,
        String number,
        UUID networkId,
        UUID storeId,
        UUID equipmentId,
        String origin,
        UUID incidentId,
        UUID pmPlanId,
        String title,
        String priority,
        UUID slaPolicyId,
        String status,
        UUID contractorId,
        UUID technicianId,
        Instant reactionDeadline,
        Instant arrivalDeadline,
        Instant resolutionDeadline,
        List<Map<String, Object>> checklistTemplate,
        Instant createdAt) {

    public static WorkOrderStateView from(WorkOrderSnapshot snapshot) {
        return new WorkOrderStateView(snapshot.id(), snapshot.number(), snapshot.networkId(),
                snapshot.storeId(), snapshot.equipmentId(), snapshot.origin(), snapshot.incidentId(),
                snapshot.pmPlanId(), snapshot.title(), snapshot.priority(), snapshot.slaPolicyId(),
                snapshot.status(), snapshot.contractorId(), snapshot.technicianId(),
                snapshot.reactionDeadline(), snapshot.arrivalDeadline(), snapshot.resolutionDeadline(),
                snapshot.checklistTemplate(), snapshot.createdAt());
    }
}
