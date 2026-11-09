package ru.storeops.core.ops.domain;

/**
 * Жизненный цикл наряда (system-design v0.3, раздел 4; CHECK в БД V1).
 *
 * <pre>
 * NEW ──assign──▶ ASSIGNED ──acknowledge──▶ ACKNOWLEDGED ──en_route──▶ EN_ROUTE
 * ▲                   │ reassign ▲                (check-in)               │ (check-in)
 * │                   ▼          │                                         ▼
 * REOPENED ◀──reject── SUBMITTED ──accept──▶ ACCEPTED ──close──▶ CLOSED
 * (CANCELLED — из NEW/ASSIGNED/ACKNOWLEDGED/EN_ROUTE/IN_PROGRESS)
 * </pre>
 */
public enum WorkOrderStatus {
    NEW,
    ASSIGNED,
    ACKNOWLEDGED,
    EN_ROUTE,
    IN_PROGRESS,
    SUBMITTED,
    ACCEPTED,
    CLOSED,
    REOPENED,
    CANCELLED
}
