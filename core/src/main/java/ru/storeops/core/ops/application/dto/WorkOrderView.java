package ru.storeops.core.ops.application.dto;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import ru.storeops.core.ops.domain.StatusHistoryEntry;

/** Представление наряда для API (OpenAPI WorkOrderView; агрегаты других контекстов — их владельцы). */
public record WorkOrderView(
        UUID id,
        String number,
        UUID networkId,
        UUID storeId,
        String storeName,
        UUID equipmentId,
        String origin,
        UUID incidentId,
        UUID pmPlanId,
        String title,
        String description,
        String priority,
        UUID slaPolicyId,
        String status,
        UUID contractorId,
        String contractorName,
        UUID technicianId,
        String technicianName,
        Instant plannedWindowFrom,
        Instant plannedWindowTo,
        Instant reactionDeadline,
        Instant arrivalDeadline,
        Instant resolutionDeadline,
        boolean reactionBreached,
        boolean arrivalBreached,
        boolean resolutionBreached,
        String cancelReason,
        UUID createdBy,
        String createdByName,
        Instant createdAt,
        Instant acceptedAt,
        Instant closedAt,
        List<Map<String, Object>> checklistTemplate,
        List<StatusHistoryEntry> statusHistory,
        ActSnapshot act,
        List<SlaTimerSnapshot> slaTimers,
        List<VisitSnapshot> visits,
        List<PartConsumptionSnapshot> parts,
        List<AcceptanceSnapshot> acceptances,
        List<AttachmentSnapshot> attachments) {

    /** Краткое представление для списков (без истории, акта и агрегатов). */
    public WorkOrderView withoutHistory() {
        return new WorkOrderView(id, number, networkId, storeId, storeName, equipmentId, origin, incidentId,
                pmPlanId, title, description, priority, slaPolicyId, status, contractorId, contractorName,
                technicianId, technicianName, plannedWindowFrom, plannedWindowTo, reactionDeadline,
                arrivalDeadline, resolutionDeadline, reactionBreached, arrivalBreached, resolutionBreached,
                cancelReason, createdBy, createdByName, createdAt, acceptedAt, closedAt, checklistTemplate,
                null, null, null, null, null, null, null);
    }
}
