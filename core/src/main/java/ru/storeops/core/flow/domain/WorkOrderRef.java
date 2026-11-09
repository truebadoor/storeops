package ru.storeops.core.flow.domain;

import java.util.UUID;

/**
 * Данные наряда, достаточные для выбора получателей уведомления. Заполняется из payload
 * доменного события (состояние на момент события), при неполноте — из snapshot наряда
 * (WorkOrderPort). Плоская record — тестируема без Spring.
 */
public record WorkOrderRef(
        UUID workOrderId,
        String number,
        UUID networkId,
        UUID storeId,
        UUID contractorId,
        UUID technicianId,
        String timerKind) {

    public static final String ENTITY_TYPE = "work_order";
}
