package ru.storeops.core.ops.domain;

import java.util.UUID;

/**
 * Фильтр списка нарядов. contractorId для пользователя-подрядчика перекрывается
 * токеном (CurrentUser.contractorId) в application-слое.
 */
public record WorkOrderFilter(
        WorkOrderStatus status,
        WorkOrderOrigin origin,
        UUID networkId,
        UUID storeId,
        UUID equipmentId,
        UUID contractorId,
        UUID technicianId,
        Priority priority,
        boolean overdueOnly,
        String q) {

    public static WorkOrderFilter empty() {
        return new WorkOrderFilter(null, null, null, null, null, null, null, null, false, null);
    }
}
